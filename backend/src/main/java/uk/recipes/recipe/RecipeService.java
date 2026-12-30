package uk.recipes.recipe;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import uk.recipes.cooking.CookApi.CookView;
import uk.recipes.cooking.CookLog;
import uk.recipes.ingredient.IngredientCatalogue;
import uk.recipes.ingredient.IngredientLineParser;
import uk.recipes.ingredient.ParsedLine;
import uk.recipes.recipe.RecipeApi.IngredientLine;
import uk.recipes.recipe.RecipeApi.LineSwap;
import uk.recipes.shopping.ShopLearning;
import uk.recipes.shopping.ShopScores;
import uk.recipes.recipe.RecipeApi.RecipeRequest;
import uk.recipes.recipe.RecipeApi.RecipeView;
import uk.recipes.web.ProblemException;

@Service
@Transactional
public class RecipeService {

	static final String STALE = "This recipe was changed somewhere else. Reload it to see the latest version, then make your change again.";

	private static final Pattern STEP_NUMBER = Pattern.compile("^(?:[-•*–·]\\s+|(?:step\\s*)?\\d{1,3}\\s*[.):]\\s*)",
			Pattern.CASE_INSENSITIVE);

	private final RecipeRepository recipes;
	private final TagRepository tags;
	private final IngredientLineParser parser;
	private final IngredientCatalogue catalogue;
	private final CookLog cookLog;
	private final JdbcClient jdbc;
	private final ShopLearning learning;
	private final Clock clock;

	RecipeService(RecipeRepository recipes, TagRepository tags, IngredientLineParser parser,
			IngredientCatalogue catalogue, CookLog cookLog, JdbcClient jdbc, ShopLearning learning, Clock clock) {
		this.learning = learning;
		this.recipes = recipes;
		this.tags = tags;
		this.parser = parser;
		this.catalogue = catalogue;
		this.cookLog = cookLog;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	public RecipeView create(UUID householdId, RecipeRequest input) {
		Recipe recipe = new Recipe(householdId);
		apply(recipe, input);
		return view(recipes.saveAndFlush(recipe));
	}

	@Transactional(readOnly = true)
	public RecipeView get(UUID householdId, UUID id) {
		return view(live(householdId, id));
	}

	RecipeView update(UUID householdId, UUID id, RecipeRequest input) {
		if (input.version() == null) {
			throw ProblemException.field("version", "Send the version you edited.");
		}
		Recipe recipe = live(householdId, id);
		if (recipe.getVersion() != input.version()) {
			throw new ProblemException(HttpStatus.CONFLICT, STALE);
		}
		apply(recipe, input);
		return view(recipes.saveAndFlush(recipe));
	}

	/** Deleting archives, so purchase history survives and Undo can bring it back. */
	void archive(UUID householdId, UUID id) {
		live(householdId, id).archive(clock.instant());
	}

	RecipeView restore(UUID householdId, UUID id) {
		Recipe recipe = recipes.findByIdAndHouseholdId(id, householdId).orElseThrow(ProblemException::notFound);
		recipe.restore(clock.instant());
		return view(recipes.saveAndFlush(recipe));
	}

	/** Picks one of the recipe's dish photos as its cover, or with null goes back to the newest. */
	RecipeView setCover(UUID householdId, UUID id, UUID photoId) {
		int changed = jdbc.sql("""
				update recipe set cover_photo_id = :photo
				where id = :id and household_id = :household and archived_at is null
				""").param("photo", photoId).param("id", id).param("household", householdId).update();
		if (changed == 0) {
			throw ProblemException.notFound();
		}
		if (photoId != null) {
			boolean ours = jdbc.sql("""
					select exists (select 1 from photo where id = :photo and recipe_id = :id and kind = 'dish')
					""").param("photo", photoId).param("id", id).query(Boolean.class).single();
			if (!ours) {
				throw ProblemException.field("photoId", "Choose one of this recipe’s photos.");
			}
		}
		return view(live(householdId, id));
	}

	private Recipe live(UUID householdId, UUID id) {
		return recipes.findByIdAndHouseholdId(id, householdId)
			.filter(r -> !r.isArchived())
			.orElseThrow(ProblemException::notFound);
	}

	private void apply(Recipe recipe, RecipeRequest input) {
		recipe.setDetails(input.title().strip(), blankToNull(input.description()), sourceUrl(input.sourceUrl()),
				input.servings(), input.prepMinutes(), input.cookMinutes(), clock.instant());
		recipe.replaceIngredients(lines(recipe.getHouseholdId(), input.ingredientLines()));
		recipe.replaceSteps(steps(input.stepLines()));
		recipe.replaceTags(tags(recipe.getHouseholdId(), input.tagNames()));
	}

	/** Headings start a section and aren't saved as lines. A line that can't be read is still saved. */
	private List<RecipeIngredient> lines(UUID householdId, List<String> typed) {
		List<RecipeIngredient> lines = new ArrayList<>();
		String section = null;
		for (ParsedLine line : parser.parseAll(typed)) {
			if (line.isSection()) {
				section = line.section().isEmpty() ? null : line.section();
				continue;
			}
			UUID ingredientId = line.name() == null ? null : catalogue.idFor(householdId, line.name());
			lines.add(new RecipeIngredient(lines.size(), section, line, ingredientId));
		}
		return lines;
	}

	/** One step per entry. Numbers typed at the start are dropped, because the method is numbered anyway. */
	public static List<String> steps(List<String> typed) {
		List<String> steps = new ArrayList<>();
		for (String step : typed) {
			if (step == null) {
				continue;
			}
			String text = STEP_NUMBER.matcher(step.strip()).replaceFirst("").strip();
			if (!text.isEmpty()) {
				steps.add(text);
			}
		}
		return steps;
	}

	private Set<Tag> tags(UUID householdId, List<String> typed) {
		Map<String, String> wanted = new LinkedHashMap<>();
		for (String name : typed) {
			String tidy = name == null ? "" : name.strip().replaceAll("\\s+", " ");
			if (!tidy.isEmpty()) {
				wanted.putIfAbsent(tidy.toLowerCase(Locale.ROOT), tidy);
			}
		}
		if (wanted.isEmpty()) {
			return Set.of();
		}
		Map<String, Tag> existing = new LinkedHashMap<>();
		for (Tag tag : tags.findByNames(householdId, wanted.keySet())) {
			existing.put(tag.getName().toLowerCase(Locale.ROOT), tag);
		}
		Set<Tag> result = new LinkedHashSet<>();
		wanted.forEach((key, name) -> result.add(existing.computeIfAbsent(key, k -> tags.save(new Tag(householdId, name)))));
		return result;
	}

	private static String sourceUrl(String url) {
		String tidy = blankToNull(url);
		if (tidy == null) {
			return null;
		}
		try {
			URI uri = new URI(tidy);
			String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
			if ((scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null) {
				return tidy;
			}
		}
		catch (URISyntaxException e) {
			// falls through to the message below
		}
		throw ProblemException.field("sourceUrl", "Use a web address that starts with https://");
	}

	private static String blankToNull(String text) {
		return text == null || text.isBlank() ? null : text.strip();
	}

	private RecipeView view(Recipe recipe) {
		Set<UUID> cupboard = new LinkedHashSet<>(jdbc.sql("select ingredient_id from cupboard_item where household_id = :household")
			.param("household", recipe.getHouseholdId()).query(UUID.class).list());
		UUID household = recipe.getHouseholdId();
		Map<UUID, ShopScores.Suggestion> shops = learning.suggestAll(household,
				recipe.getIngredients().stream().map(RecipeIngredient::getIngredientId).toList());
		Set<UUID> guided = new java.util.HashSet<>(jdbc.sql("""
				select d.ingredient_id from ingredient_guide d join recipe_ingredient ri on ri.ingredient_id = d.ingredient_id
				where ri.recipe_id = :recipe
				""").param("recipe", recipe.getId()).query(UUID.class).list());
		record Active(UUID ingredientId, UUID substitutionId, String name, boolean allInCupboard) {
		}
		Map<UUID, Active> swaps = new java.util.HashMap<>();
		jdbc.sql("""
				select a.ingredient_id, s.id, s.name,
				  not exists (select 1 from substitution_part p where p.substitution_id = s.id
				    and not exists (select 1 from cupboard_item c where c.household_id = :household and c.ingredient_id = p.ingredient_id))
				    as all_in
				from active_swap a join substitution s on s.id = a.substitution_id where a.recipe_id = :recipe
				""").param("recipe", recipe.getId()).param("household", household)
			.query((rs, n) -> new Active(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4)))
			.list().forEach(a -> swaps.put(a.ingredientId(), a));
		List<IngredientLine> lines = recipe.getIngredients().stream()
			.map(i -> {
				UUID ingredient = i.isNeedsCheck() ? null : i.getIngredientId();
				Active swap = ingredient == null ? null : swaps.get(ingredient);
				ShopScores.Suggestion shop = ingredient == null ? null : shops.get(ingredient);
				boolean inCupboard = swap != null ? swap.allInCupboard() : ingredient != null && cupboard.contains(ingredient);
				return new IngredientLine(i.getId(), i.getSection(), i.getRawText(), i.getName(),
					i.getQuantity() == null ? null : i.getQuantity().doubleValue(),
					i.getQuantityMax() == null ? null : i.getQuantityMax().doubleValue(), i.getUnit(),
					i.getPreparation(), i.isOptional(), i.isNeedsCheck(), inCupboard, ingredient,
					shop == null ? null : shop.shopName(), ingredient != null && guided.contains(ingredient),
					swap == null ? null : new LineSwap(swap.substitutionId(), swap.name()));
			})
			.toList();
		int toBuy = (int) lines.stream().filter(l -> !l.optional() && (l.needsCheck() || !l.inCupboard())).count();
		boolean onList = jdbc.sql("""
				select exists (select 1 from shopping_batch b join shopping_list l on l.id = b.list_id
				               where b.recipe_id = :recipe and l.status = 'active')
				""").param("recipe", recipe.getId()).query(Boolean.class).single();
		List<String> tagNames = recipe.getTags().stream().map(Tag::getName)
			.sorted(String.CASE_INSENSITIVE_ORDER).toList();
		List<CookView> cooks = cookLog.forRecipe(recipe.getId());
		UUID picked = recipe.getCoverPhotoId();
		UUID sourcePhoto = jdbc.sql("""
				select id from photo where recipe_id = :recipe and kind = 'source' order by created_at desc limit 1
				""").param("recipe", recipe.getId()).query(UUID.class).optional().orElse(null);
		UUID imported = jdbc.sql("select " + CookLog.IMPORTED_PHOTO + " from recipe r where r.id = :recipe")
			.param("recipe", recipe.getId()).query(UUID.class).optional().orElse(null);
		return new RecipeView(recipe.getId(), recipe.getTitle(), recipe.getDescription(), recipe.getSourceUrl(),
				recipe.getServings(), recipe.getPrepMinutes(), recipe.getCookMinutes(), recipe.getVersion(), tagNames,
				lines, recipe.getSteps().stream().map(RecipeStep::getText).toList(), cooks.size(),
				cooks.stream().map(CookView::cookedOn).max(LocalDate::compareTo).orElse(null), cooks,
				CookLog.latestNote(cooks), cover(picked, CookLog.newestPhoto(cooks), imported), picked != null, toBuy,
				onList, sourcePhoto);
	}

	/** The picked cover, else the newest dish photo, else the photo it was imported with. */
	private static UUID cover(UUID picked, UUID newestDish, UUID imported) {
		return picked != null ? picked : newestDish != null ? newestDish : imported;
	}
}
