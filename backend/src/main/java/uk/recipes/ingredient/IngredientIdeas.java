package uk.recipes.ingredient;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ai.AiCalls;
import uk.recipes.ai.IdeasService;
import uk.recipes.ai.IdeasService.Part;
import uk.recipes.ai.IdeasService.Places;
import uk.recipes.ai.IdeasService.SwapIdea;
import uk.recipes.ai.IdeasService.SwapQuestion;
import uk.recipes.ingredient.HelpApi.HelpView;
import uk.recipes.web.ProblemException;

/**
 * "Ask for more ideas" and the web lookup for places to buy, both only when the user taps. Answers are kept
 * for {@link #REUSE_FOR}: asking again in that time shows them again without a new call. AI swaps are
 * saved unconfirmed, labelled as AI, and ranked after every other swap.
 */
@Service
public class IngredientIdeas {

	public static final Duration REUSE_FOR = Duration.ofDays(90);

	static final String NO_IDEAS = "No ideas right now. Try again later.";

	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** How the allergen note names each of the UK's major allergens. */
	private static final Map<String, String> ALLERGEN_NAMES = Map.ofEntries(Map.entry("celery", "celery"),
			Map.entry("cereals containing gluten", "gluten"), Map.entry("crustaceans", "crustaceans"),
			Map.entry("eggs", "egg"), Map.entry("fish", "fish"), Map.entry("lupin", "lupin"), Map.entry("milk", "milk"),
			Map.entry("molluscs", "molluscs"), Map.entry("mustard", "mustard"), Map.entry("tree nuts", "tree nuts"),
			Map.entry("peanuts", "peanuts"), Map.entry("sesame", "sesame"), Map.entry("soya", "soya"),
			Map.entry("sulphites", "sulphites"));

	private final JdbcClient jdbc;
	private final IngredientHelpService help;
	private final IngredientCatalogue catalogue;
	private final IdeasService ideas;
	private final AiCalls calls;
	private final TransactionTemplate tx;
	private final Clock clock;

	IngredientIdeas(JdbcClient jdbc, IngredientHelpService help, IngredientCatalogue catalogue, IdeasService ideas,
			AiCalls calls, TransactionTemplate tx, Clock clock) {
		this.jdbc = jdbc;
		this.help = help;
		this.catalogue = catalogue;
		this.ideas = ideas;
		this.calls = calls;
		this.tx = tx;
		this.clock = clock;
	}

	/** Swaps. Sends only the ingredient, its recipe line and title, and the cupboard's ingredient names. */
	HelpView swaps(UUID householdId, UUID ingredientId, UUID recipeId) {
		String name = name(householdId, ingredientId);
		String title = null;
		String line = null;
		if (recipeId != null) {
			help.ownRecipe(householdId, recipeId);
			title = jdbc.sql("select title from recipe where id = :id").param("id", recipeId).query(String.class).single();
			line = jdbc.sql("""
					select raw_text from recipe_ingredient where recipe_id = :recipe and ingredient_id = :ingredient
					order by position limit 1""")
				.param("recipe", recipeId).param("ingredient", ingredientId).query(String.class).optional().orElse(null);
		}
		if (!asked(householdId, ingredientId, "swaps")) {
			List<String> cupboard = jdbc.sql("""
					select g.name from cupboard_item c join ingredient g on g.id = c.ingredient_id
					where c.household_id = :household order by lower(g.name)""")
				.param("household", householdId).query(String.class).list();
			SwapQuestion question = new SwapQuestion(name, line, title, cupboard);
			List<SwapIdea> found;
			try {
				found = calls.run(householdId, "swaps", () -> ideas.swaps(question));
			}
			catch (AiCalls.Unavailable e) {
				throw calls.problem(e, NO_IDEAS);
			}
			tx.executeWithoutResult(s -> saveSwaps(householdId, ingredientId, name, found));
		}
		return help.help(householdId, ingredientId, recipeId);
	}

	/** Places to buy it, from a web search that skips the big supermarkets' own sites. Sends only its name. */
	HelpView places(UUID householdId, UUID ingredientId, UUID recipeId) {
		String name = name(householdId, ingredientId);
		if (recipeId != null) {
			help.ownRecipe(householdId, recipeId);
		}
		if (!asked(householdId, ingredientId, "places")) {
			Places found;
			try {
				found = calls.run(householdId, "places", () -> ideas.places(name));
			}
			catch (AiCalls.Unavailable e) {
				throw calls.problem(e, NO_IDEAS);
			}
			remember(householdId, ingredientId, "places", JSON.writeValueAsString(found));
		}
		return help.help(householdId, ingredientId, recipeId);
	}

	private void saveSwaps(UUID householdId, UUID ingredientId, String ingredient, List<SwapIdea> found) {
		Set<String> taken = new HashSet<>(jdbc.sql("""
				select lower(name) from substitution where ingredient_id = :id and (household_id is null or household_id = :household)
				""").param("id", ingredientId).param("household", householdId).query(String.class).list());
		taken.add(ingredient.toLowerCase(Locale.ROOT));
		Instant now = clock.instant();
		for (SwapIdea idea : found) {
			if (!taken.add(idea.name().toLowerCase(Locale.ROOT))) {
				continue;
			}
			record Use(UUID id, Double factor) {
			}
			List<Use> parts = new ArrayList<>();
			for (Part part : idea.parts()) {
				UUID id = catalogue.idFor(householdId, part.name());
				if (!id.equals(ingredientId) && parts.stream().noneMatch(u -> u.id().equals(id))) {
					parts.add(new Use(id, part.factor()));
				}
			}
			if (parts.isEmpty()) {
				continue;
			}
			UUID swapId = UUID.randomUUID();
			jdbc.sql("""
					insert into substitution (id, household_id, ingredient_id, name, ratio_text, effect, allergen_note, origin,
					  position, created_at)
					values (:id, :household, :ingredient, :name, :how, :effect, :allergen, 'ai', null, :now)""")
				.param("id", swapId).param("household", householdId).param("ingredient", ingredientId)
				.param("name", idea.name()).param("how", idea.how()).param("effect", idea.effect())
				.param("allergen", allergenNote(idea.allergens())).param("now", Timestamp.from(now))
				.update();
			for (int i = 0; i < parts.size(); i++) {
				Use use = parts.get(i);
				jdbc.sql("""
						insert into substitution_part (substitution_id, position, ingredient_id, factor)
						values (:swap, :position, :ingredient, :factor)""")
					.param("swap", swapId).param("position", i).param("ingredient", use.id())
					.param("factor", use.factor() == null ? null : BigDecimal.valueOf(use.factor()))
					.update();
			}
		}
		remember(householdId, ingredientId, "swaps", null);
	}

	/** "May add soya and gluten. Check the label." Never a promise that a swap is safe. */
	static String allergenNote(List<String> allergens) {
		List<String> names = allergens.stream().map(a -> ALLERGEN_NAMES.get(a.toLowerCase(Locale.ROOT)))
			.filter(n -> n != null).distinct().toList();
		if (names.isEmpty()) {
			return null;
		}
		String list = names.size() == 1 ? names.getFirst()
				: String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
		return "May add " + list + ". Check the label.";
	}

	private void remember(UUID householdId, UUID ingredientId, String kind, String answer) {
		jdbc.sql("""
				insert into ai_answer (household_id, ingredient_id, kind, answer, created_at)
				values (:household, :ingredient, :kind, cast(:answer as jsonb), :now)
				on conflict (household_id, ingredient_id, kind) do update set answer = excluded.answer, created_at = excluded.created_at
				""").param("household", householdId).param("ingredient", ingredientId).param("kind", kind)
			.param("answer", answer).param("now", Timestamp.from(clock.instant()))
			.update();
	}

	private boolean asked(UUID householdId, UUID ingredientId, String kind) {
		return jdbc.sql("""
				select exists (select 1 from ai_answer where household_id = :household and ingredient_id = :ingredient
				  and kind = :kind and created_at > :since)""")
			.param("household", householdId).param("ingredient", ingredientId).param("kind", kind)
			.param("since", Timestamp.from(clock.instant().minus(REUSE_FOR)))
			.query(Boolean.class).single();
	}

	private String name(UUID householdId, UUID ingredientId) {
		return jdbc.sql("select name from ingredient where id = :id and (household_id = :household or household_id is null)")
			.param("id", ingredientId).param("household", householdId).query(String.class).optional()
			.orElseThrow(ProblemException::notFound);
	}
}
