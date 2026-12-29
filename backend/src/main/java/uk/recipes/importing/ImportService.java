package uk.recipes.importing;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;
import uk.recipes.importing.ImportApi.DraftLine;
import uk.recipes.importing.ImportApi.DraftRecipe;
import uk.recipes.importing.ImportApi.ImportView;
import uk.recipes.importing.PageFetcher.FetchException;
import uk.recipes.ingredient.IngredientLineParser;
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

	static final String NO_RECIPE = "We couldn’t read a recipe on that page. Copy its text and paste it here.";

	private static final Logger log = LoggerFactory.getLogger(ImportService.class);
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final PageFetcher fetcher;
	private final RecipeExtractor extractor;
	private final TextSorter sorter;
	private final IngredientLineParser parser;
	private final RecipeService recipes;
	private final AttemptLimiter linkImports;
	private final JdbcClient jdbc;
	private final Clock clock;

	ImportService(PageFetcher fetcher, RecipeExtractor extractor, TextSorter sorter, IngredientLineParser parser,
			RecipeService recipes, AttemptLimiter linkImports, JdbcClient jdbc, Clock clock) {
		this.fetcher = fetcher;
		this.extractor = extractor;
		this.sorter = sorter;
		this.parser = parser;
		this.recipes = recipes;
		this.linkImports = linkImports;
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
		return insert(householdId, "link", source, null, draft(found, source));
	}

	ImportView fromText(UUID householdId, String text) {
		ExtractedRecipe sorted = sorter.sort(text);
		return insert(householdId, "text", null, text.strip(), draft(sorted, null));
	}

	ImportView get(UUID householdId, UUID id) {
		return jdbc.sql("""
				select id, kind, source_url, source_text, created_at, draft from import_draft
				where id = :id and household_id = :household and created_at > :oldest""")
			.param("id", id)
			.param("household", householdId)
			.param("oldest", Timestamp.from(clock.instant().minus(KEEP_FOR)))
			.query((rs, n) -> new ImportView(rs.getObject("id", UUID.class), rs.getString("kind"),
					rs.getString("source_url"), rs.getString("source_text"), rs.getTimestamp("created_at").toInstant(),
					JSON.readValue(rs.getString("draft"), DraftRecipe.class)))
			.optional()
			.orElseThrow(ProblemException::notFound);
	}

	void discard(UUID householdId, UUID id) {
		int deleted = jdbc.sql("delete from import_draft where id = :id and household_id = :household")
			.param("id", id)
			.param("household", householdId)
			.update();
		if (deleted == 0) {
			throw ProblemException.notFound();
		}
	}

	/** Saves the checked recipe, which may still have lines marked to check, and deletes the draft. */
	@Transactional
	RecipeView save(UUID householdId, UUID id, RecipeRequest checked) {
		get(householdId, id);
		RecipeView saved = recipes.create(householdId, checked);
		discard(householdId, id);
		return saved;
	}

	@Scheduled(cron = "0 17 3 * * *")
	void deleteOldDrafts() {
		int deleted = jdbc.sql("delete from import_draft where created_at <= :oldest")
			.param("oldest", Timestamp.from(clock.instant().minus(KEEP_FOR)))
			.update();
		if (deleted > 0) {
			log.info("Deleted {} import drafts older than {} days", deleted, KEEP_FOR.toDays());
		}
	}

	private ImportView insert(UUID householdId, String kind, String sourceUrl, String sourceText, DraftRecipe draft) {
		UUID id = UUID.randomUUID();
		Instant now = clock.instant();
		jdbc.sql("""
				insert into import_draft (id, household_id, kind, source_url, source_text, draft, created_at)
				values (:id, :household, :kind, :url, :text, cast(:draft as jsonb), :now)""")
			.param("id", id)
			.param("household", householdId)
			.param("kind", kind)
			.param("url", sourceUrl)
			.param("text", sourceText)
			.param("draft", JSON.writeValueAsString(draft))
			.param("now", Timestamp.from(now))
			.update();
		return new ImportView(id, kind, sourceUrl, sourceText, now, draft);
	}

	private DraftRecipe draft(ExtractedRecipe found, String sourceUrl) {
		List<DraftLine> lines = found.ingredients().stream()
			.map(line -> new DraftLine(line, parser.parse(line).needsCheck()))
			.toList();
		return new DraftRecipe(found.title(), found.description(), found.servings(), found.prepMinutes(),
				found.cookMinutes(), sourceUrl, lines, RecipeService.steps(found.steps()));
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
