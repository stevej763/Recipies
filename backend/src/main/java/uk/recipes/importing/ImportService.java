package uk.recipes.importing;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ai.AiCalls;
import uk.recipes.ai.IdeasService;
import uk.recipes.ai.IdeasService.PhotoQuestion;
import uk.recipes.ai.IdeasService.PhotoReading;
import uk.recipes.importing.ImportApi.DraftLine;
import uk.recipes.importing.ImportApi.DraftRecipe;
import uk.recipes.importing.ImportApi.BoxRequest;
import uk.recipes.importing.ImportApi.ImportView;
import uk.recipes.importing.ImportApi.ReadRequest;
import uk.recipes.importing.PageFetcher.FetchException;
import uk.recipes.importing.PhotoRecipeReader.PhotoRead;
import uk.recipes.photo.PhotoProcessor;
import uk.recipes.ingredient.IngredientLineParser;
import uk.recipes.photo.PhotoService;
import uk.recipes.photo.PhotoService.Unattached;
import uk.recipes.photo.PhotoView;
import uk.recipes.recipe.RecipeApi.RecipeRequest;
import uk.recipes.recipe.RecipeApi.RecipeView;
import uk.recipes.recipe.RecipeService;
import uk.recipes.web.AttemptLimiter;
import uk.recipes.web.ProblemException;

/**
 * Every import becomes a draft the user checks beside its source. Nothing joins the collection until
 * they save it. Drafts are deleted on save, on discard, or after {@link #KEEP_FOR}.
 */
@Service
class ImportService {

	static final Duration KEEP_FOR = Duration.ofDays(7);

	static final String CANT_READ = "We couldn’t read the photo just now. Try again, or type the recipe in.";

	static final String NO_RECIPE = "We couldn’t read a recipe on that page. Copy its text and paste it here, or use a photo.";

	private static final Logger log = LoggerFactory.getLogger(ImportService.class);
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final PageFetcher fetcher;
	private final RecipeExtractor extractor;
	private final TextSorter sorter;
	private final IngredientLineParser parser;
	private final RecipeService recipes;
	private final AttemptLimiter linkImports;
	private final AttemptLimiter photoReads;
	private final PhotoService photos;
	private final IdeasService ideas;
	private final AiCalls calls;
	private final PhotoRecipeReader photoReader;
	private final JdbcClient jdbc;
	private final Clock clock;

	ImportService(PageFetcher fetcher, RecipeExtractor extractor, TextSorter sorter, IngredientLineParser parser,
			RecipeService recipes, AttemptLimiter linkImports, AttemptLimiter photoReads, PhotoService photos,
			IdeasService ideas, AiCalls calls, PhotoRecipeReader photoReader, JdbcClient jdbc, Clock clock) {
		this.fetcher = fetcher;
		this.extractor = extractor;
		this.sorter = sorter;
		this.parser = parser;
		this.recipes = recipes;
		this.linkImports = linkImports;
		this.photoReads = photoReads;
		this.photos = photos;
		this.ideas = ideas;
		this.calls = calls;
		this.photoReader = photoReader;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Not transactional: the page is fetched before anything is written. */
	ImportView fromLink(UUID householdId, String link) {
		String url = link.strip();
		if (!url.matches("(?i)^https?://\\S+$")) {
			throw ProblemException.field("url", "Paste a link that starts with https://");
		}
		String key = "household:" + householdId;
		linkImports.check(key);
		linkImports.recordFailure(key); // every fetch counts, so the app can't be used to fetch pages without limit

		PageFetcher.Page page;
		try {
			page = fetcher.fetch(url);
		}
		catch (FetchException e) {
			log.info("Link import refused for {}: {} ({})", hostOf(url), e.problem(), e.getMessage());
			throw problem(e.problem());
		}
		ExtractedRecipe found = extractor.extract(page.html(), page.uri())
			.orElseThrow(() -> pasteInstead(NO_RECIPE));
		String source = page.uri().toString();
		Unattached picture = picture(householdId, found.imageUrl());
		try {
			return insert(householdId, "link", source, null, draft(found, source), picture);
		}
		catch (RuntimeException e) {
			if (picture != null) {
				photos.removeUnattached(List.of(picture.key()));
			}
			throw e;
		}
	}

	/**
	 * The page's picture of the dish, fetched and re-encoded like any photo, to become the recipe's cover
	 * until it has a dish photo. Missing or broken pictures are skipped: the recipe matters, not the photo.
	 */
	private Unattached picture(UUID householdId, String imageUrl) {
		if (imageUrl == null) {
			return null;
		}
		try {
			return photos.storeUnattached(householdId, fetcher.fetchImage(imageUrl));
		}
		catch (FetchException e) {
			log.info("Skipped the picture from {}: {} ({})", hostOf(imageUrl), e.problem(), e.getMessage());
		}
		catch (ProblemException e) {
			log.info("Skipped the picture from {}: {}", hostOf(imageUrl), e.getMessage());
		}
		return null;
	}

	ImportView fromText(UUID householdId, String text) {
		ExtractedRecipe sorted = sorter.sort(text);
		return insert(householdId, "text", null, text.strip(), draft(sorted, null), null);
	}

	/**
	 * Keeps a photo of a recipe page as a draft, to be read with {@link #read}. The photo is re-encoded,
	 * so it carries no location. Refused when AI can't read it, which is the only reader.
	 */
	ImportView fromPhoto(UUID householdId, byte[] upload) {
		try {
			calls.check();
		}
		catch (AiCalls.Unavailable e) {
			throw calls.problem(e, CANT_READ);
		}
		Unattached photo = photos.storeUnattached(householdId, upload);
		UUID id = UUID.randomUUID();
		Instant now = clock.instant();
		DraftRecipe empty = new DraftRecipe(null, null, null, null, null, null, List.of(), List.of(), null);
		try {
			jdbc.sql("""
					insert into import_draft (id, household_id, kind, photo_id, photo_key, photo_width, photo_height,
						draft, created_at)
					values (:id, :household, 'photo', :photo, :key, :width, :height, cast(:draft as jsonb), :now)""")
				.param("id", id)
				.param("household", householdId)
				.param("photo", photo.id())
				.param("key", photo.key())
				.param("width", photo.width())
				.param("height", photo.height())
				.param("draft", JSON.writeValueAsString(empty))
				.param("now", Timestamp.from(now))
				.update();
		}
		catch (RuntimeException e) {
			photos.removeUnattached(List.of(photo.key()));
			throw e;
		}
		return new ImportView(id, "photo", null, null, now, empty,
				new PhotoView(photo.id(), photo.width(), photo.height()), false);
	}

	/** A box drawn on the photo, in fractions of its width and height from the top left. */
	record Box(double x, double y, double width, double height) {
	}

	/** The whole page is sent at this size; a box at most this size too. */
	private static final int PAGE = 2048;
	/** With boxes, the whole page is only for the title and servings, so it goes smaller. */
	private static final int PAGE_BESIDE_BOXES = 1024;

	/**
	 * Reads a photo draft with AI: the whole photo, or the ingredients box and an optional method box, each
	 * sent as its own picture beside the whole page. Only the photo is sent. Not transactional: reading takes
	 * a few seconds.
	 */
	ImportView read(UUID householdId, UUID id, ReadRequest request) {
		Draft draft = draft(householdId, id);
		if (!"photo".equals(draft.view().kind())) {
			throw new ProblemException(HttpStatus.CONFLICT, "Only a photo can be read.");
		}
		Box ingredients = box(request == null ? null : request.ingredients());
		Box method = box(request == null ? null : request.method());
		if (method != null && ingredients == null) {
			throw ProblemException.field("ingredients", "Mark the ingredients before the method.");
		}

		String key = "household:" + householdId;
		photoReads.check(key);
		photoReads.recordFailure(key); // each reading counts, so readings can't be run up without limit
		byte[] jpeg = photos.readUnattached(draft.stored().key(), PhotoService.Size.LARGE)
			.orElseThrow(ProblemException::notFound);
		PhotoQuestion question = ingredients == null ? new PhotoQuestion(part(jpeg, null, PAGE), null, null)
				: new PhotoQuestion(part(jpeg, null, PAGE_BESIDE_BOXES), part(jpeg, ingredients, PAGE),
						method == null ? null : part(jpeg, method, PAGE));
		PhotoReading found;
		try {
			found = calls.run(householdId, "photo", () -> ideas.readPhoto(question));
		}
		catch (AiCalls.Unavailable e) {
			throw calls.problem(e, CANT_READ);
		}

		PhotoRead read = photoReader.read(found, ingredients == null || method != null);
		ExtractedRecipe recipe = read.recipe();
		DraftRecipe filled = new DraftRecipe(recipe.title(), null, recipe.servings(), recipe.prepMinutes(),
				recipe.cookMinutes(), null, read.lines(), RecipeService.steps(recipe.steps()), read.readBadly());
		int updated = jdbc.sql("update import_draft set draft = cast(:draft as jsonb) where id = :id and household_id = :household")
			.param("draft", JSON.writeValueAsString(filled))
			.param("id", id)
			.param("household", householdId)
			.update();
		if (updated == 0) {
			throw ProblemException.notFound(); // discarded while it was being read
		}
		ImportView before = draft.view();
		return new ImportView(id, before.kind(), null, null, before.createdAt(), filled, before.photo(), true);
	}

	/** A photo draft's photo, for the mark and check screens. */
	Optional<byte[]> photo(UUID householdId, UUID id) {
		Draft draft = draft(householdId, id);
		return draft.view().photo() == null ? Optional.empty()
				: photos.readUnattached(draft.stored().key(), PhotoService.Size.LARGE);
	}

	ImportView get(UUID householdId, UUID id) {
		return draft(householdId, id).view();
	}

	/** A link draft's picture is kept here only: the check screen shows the photo of a page, not a dish. */
	private record Draft(ImportView view, Unattached stored) {
	}

	private Draft draft(UUID householdId, UUID id) {
		return jdbc.sql("""
				select id, kind, source_url, source_text, created_at, draft, photo_id, photo_key, photo_width,
					photo_height
				from import_draft
				where id = :id and household_id = :household and created_at > :oldest""")
			.param("id", id)
			.param("household", householdId)
			.param("oldest", Timestamp.from(clock.instant().minus(KEEP_FOR)))
			.query((rs, n) -> {
				UUID photoId = rs.getObject("photo_id", UUID.class);
				DraftRecipe recipe = JSON.readValue(rs.getString("draft"), DraftRecipe.class);
				Unattached stored = photoId == null ? null : new Unattached(photoId, rs.getString("photo_key"),
						rs.getInt("photo_width"), rs.getInt("photo_height"));
				PhotoView photo = stored == null || !"photo".equals(rs.getString("kind")) ? null
						: new PhotoView(stored.id(), stored.width(), stored.height());
				ImportView view = new ImportView(rs.getObject("id", UUID.class), rs.getString("kind"),
						rs.getString("source_url"), rs.getString("source_text"), rs.getTimestamp("created_at").toInstant(),
						recipe, photo, photo == null ? null : recipe.readBadly() != null);
				return new Draft(view, stored);
			})
			.optional()
			.orElseThrow(ProblemException::notFound);
	}

	/** Deletes a draft, and its photo once that commits. */
	@Transactional
	void discard(UUID householdId, UUID id) {
		List<Optional<String>> deleted = jdbc.sql("delete from import_draft where id = :id and household_id = :household returning photo_key")
			.param("id", id)
			.param("household", householdId)
			.query((rs, n) -> Optional.ofNullable(rs.getString(1)))
			.list();
		if (deleted.isEmpty()) {
			throw ProblemException.notFound();
		}
		photos.removeUnattached(deleted.stream().flatMap(Optional::stream).toList());
	}

	/**
	 * Saves the checked recipe, which may still have lines marked to check, and deletes the draft. A photo
	 * draft's photo is kept with the recipe as its source, and a link draft's picture as its web photo; either
	 * is its cover until it has a dish photo.
	 */
	@Transactional
	RecipeView save(UUID householdId, UUID id, RecipeRequest checked) {
		Draft draft = draft(householdId, id);
		RecipeView saved = recipes.create(householdId, checked);
		if (draft.stored() != null) {
			photos.attachImported(householdId, saved.id(), draft.stored(),
					"photo".equals(draft.view().kind()) ? PhotoService.Imported.SOURCE : PhotoService.Imported.WEB);
		}
		jdbc.sql("delete from import_draft where id = :id and household_id = :household")
			.param("id", id)
			.param("household", householdId)
			.update();
		return draft.stored() == null ? saved : recipes.get(householdId, saved.id());
	}

	/** Drafts, and their photos, go after {@link #KEEP_FOR}. */
	@Scheduled(cron = "0 17 3 * * *")
	@Transactional
	void deleteOldDrafts() {
		List<Optional<String>> deleted = jdbc.sql("delete from import_draft where created_at <= :oldest returning photo_key")
			.param("oldest", Timestamp.from(clock.instant().minus(KEEP_FOR)))
			.query((rs, n) -> Optional.ofNullable(rs.getString(1)))
			.list();
		photos.removeUnattached(deleted.stream().flatMap(Optional::stream).toList());
		if (!deleted.isEmpty()) {
			log.info("Deleted {} import drafts older than {} days", deleted.size(), KEEP_FOR.toDays());
		}
	}

	private static byte[] part(byte[] jpeg, Box box, int max) {
		return box == null ? PhotoProcessor.part(jpeg, 0, 0, 1, 1, max)
				: PhotoProcessor.part(jpeg, box.x(), box.y(), box.width(), box.height(), max);
	}

	private static Box box(BoxRequest box) {
		if (box == null) {
			return null;
		}
		// Kept inside the photo, whatever was sent.
		double x = Math.clamp(box.x(), 0, 1);
		double y = Math.clamp(box.y(), 0, 1);
		return new Box(x, y, Math.min(box.width(), 1 - x), Math.min(box.height(), 1 - y));
	}

	private ImportView insert(UUID householdId, String kind, String sourceUrl, String sourceText, DraftRecipe draft,
			Unattached picture) {
		UUID id = UUID.randomUUID();
		Instant now = clock.instant();
		jdbc.sql("""
				insert into import_draft (id, household_id, kind, source_url, source_text, draft, created_at,
					photo_id, photo_key, photo_width, photo_height)
				values (:id, :household, :kind, :url, :text, cast(:draft as jsonb), :now, :photo, :key, :width, :height)""")
			.param("id", id)
			.param("household", householdId)
			.param("kind", kind)
			.param("url", sourceUrl)
			.param("text", sourceText)
			.param("photo", picture == null ? null : picture.id())
			.param("key", picture == null ? null : picture.key())
			.param("width", picture == null ? null : picture.width())
			.param("height", picture == null ? null : picture.height())
			.param("draft", JSON.writeValueAsString(draft))
			.param("now", Timestamp.from(now))
			.update();
		return new ImportView(id, kind, sourceUrl, sourceText, now, draft, null, null);
	}

	private DraftRecipe draft(ExtractedRecipe found, String sourceUrl) {
		List<DraftLine> lines = found.ingredients().stream()
			.map(line -> new DraftLine(line, parser.parse(line).needsCheck()))
			.toList();
		return new DraftRecipe(found.title(), found.description(), found.servings(), found.prepMinutes(),
				found.cookMinutes(), sourceUrl, lines, RecipeService.steps(found.steps()), null);
	}

	private static ProblemException problem(PageFetcher.Problem problem) {
		return switch (problem) {
			case NOT_ALLOWED -> ProblemException.field("url",
					"That link goes to a private or local address, so the app won’t open it.");
			case UNREACHABLE -> pasteInstead("We couldn’t reach that site. Check the link, or copy the recipe’s text and paste it here.");
			case NOT_FOUND -> pasteInstead("That page wasn’t found. Check the link, or copy the recipe’s text and paste it here.");
			case REFUSED -> pasteInstead("That site didn’t let us read the page. Copy the recipe’s text and paste it here.");
			case TOO_BIG -> pasteInstead("That page is too big to read. Copy the recipe’s text and paste it here.");
			case TOO_SLOW -> pasteInstead("That page took too long to load. Copy the recipe’s text and paste it here.");
			case TOO_MANY_REDIRECTS -> pasteInstead("That link sends us round too many redirects. Copy the recipe’s text and paste it here.");
			case NOT_A_PAGE -> pasteInstead("That link isn’t a web page. Copy the recipe’s text and paste it here.");
		};
	}

	/** The page couldn't be used: the app opens "Paste the recipe text" instead. */
	private static ProblemException pasteInstead(String message) {
		return new ProblemException(HttpStatus.UNPROCESSABLE_CONTENT, message).with("pasteInstead", true);
	}

	private static String hostOf(String url) {
		try {
			return java.net.URI.create(url).getHost();
		}
		catch (IllegalArgumentException e) {
			return "(bad link)";
		}
	}
}
