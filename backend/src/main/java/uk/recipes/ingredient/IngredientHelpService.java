package uk.recipes.ingredient;

import java.net.URLEncoder;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.ZoneOffset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ingredient.HelpApi.AiPlaceView;
import uk.recipes.ingredient.HelpApi.AiPlacesView;
import uk.recipes.ingredient.HelpApi.BoughtView;
import uk.recipes.ingredient.HelpApi.HelpView;
import uk.recipes.ingredient.HelpApi.IngredientMatch;
import uk.recipes.ingredient.HelpApi.LinkView;
import uk.recipes.ingredient.HelpApi.SourceView;
import uk.recipes.ingredient.HelpApi.StockedView;
import uk.recipes.ingredient.HelpApi.SuggestionView;
import uk.recipes.ingredient.HelpApi.SwapView;
import uk.recipes.shopping.ShopLearning;
import uk.recipes.shopping.ShopService;
import uk.recipes.shopping.ShoppingListService;
import uk.recipes.web.ProblemException;

/**
 * The ingredient help panel: where it was bought, swaps from the cupboard, the built-in guide, links to shops'
 * own search pages and other swaps. Every place says how it is known; none claims live stock.
 */
@Service
@Transactional
public class IngredientHelpService {

	private static final List<String> ORIGIN_ORDER = List.of("built_in", "user", "ai");

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final JdbcClient jdbc;
	private final ShopLearning learning;
	private final ShoppingListService list;
	private final ShopService shops;
	private final Clock clock;

	IngredientHelpService(JdbcClient jdbc, ShopLearning learning, ShoppingListService list, ShopService shops,
			Clock clock) {
		this.clock = clock;
		this.shops = shops;
		this.jdbc = jdbc;
		this.learning = learning;
		this.list = list;
	}

	private record Head(String name, boolean builtIn, String description, String aisle, LocalDate reviewedOn, boolean inGuide) {
	}

	HelpView help(UUID householdId, UUID ingredientId, UUID recipeId) {
		shops.yours(householdId); // a new household gets its starting shops
		Head head = jdbc.sql("""
				select g.name, g.household_id is null as built_in, d.description, coalesce(d.aisle_hint, g.aisle) as aisle,
				  d.reviewed_on, d.ingredient_id is not null as in_guide
				from ingredient g left join ingredient_guide d on d.ingredient_id = g.id
				where g.id = :id and (g.household_id = :household or g.household_id is null)
				""").param("id", ingredientId).param("household", householdId)
			.query((rs, n) -> new Head(rs.getString("name"), rs.getBoolean("built_in"), rs.getString("description"),
					rs.getString("aisle"), rs.getObject("reviewed_on", LocalDate.class), rs.getBoolean("in_guide")))
			.optional().orElseThrow(ProblemException::notFound);
		if (recipeId != null) {
			ownRecipe(householdId, recipeId);
		}
		Set<UUID> cupboard = new HashSet<>(jdbc.sql("select ingredient_id from cupboard_item where household_id = :household")
			.param("household", householdId).query(UUID.class).list());

		SuggestionView suggestion = learning.suggest(householdId, ingredientId)
			.map(s -> new SuggestionView(s.shopId(), s.shopName(), s.pinned(), s.reason())).orElse(null);
		List<BoughtView> bought = learning.history(householdId, ingredientId).stream()
			.map(b -> new BoughtView(b.shopId(), b.shopName(), b.times(), b.lastOn())).toList();

		record Stocked(String name, String where, boolean yours) {
		}
		List<Stocked> guideShops = jdbc.sql("""
				select s.name, coalesce(gs.where_text, d.aisle_hint) as where_text, hs.shop_id is not null as yours
				from ingredient_guide_shop gs join shop s on s.id = gs.shop_id
				join ingredient_guide d on d.ingredient_id = gs.ingredient_id
				left join household_shop hs on hs.household_id = :household and hs.shop_id = s.id and hs.enabled
				where gs.ingredient_id = :id order by hs.position nulls last, gs.position
				""").param("household", householdId).param("id", ingredientId)
			.query((rs, n) -> new Stocked(rs.getString("name"), rs.getString("where_text"), rs.getBoolean("yours"))).list();
		// Your shops, as the design shows. If none of yours are in the guide, the others beat an empty box.
		List<Stocked> yours = guideShops.stream().filter(Stocked::yours).toList();
		List<StockedView> stocked = (yours.isEmpty() ? guideShops : yours).stream()
			.map(s -> new StockedView(s.name(), s.where())).toList();

		String query = URLEncoder.encode(head.name().replace("’", "'"), StandardCharsets.UTF_8);
		List<LinkView> links = jdbc.sql("""
				select s.name, s.search_url_template from household_shop hs join shop s on s.id = hs.shop_id
				where hs.household_id = :household and hs.enabled and s.search_url_template is not null
				order by hs.position
				""").param("household", householdId)
			.query((rs, n) -> new LinkView(rs.getString("name"), rs.getString("search_url_template").replace("{query}", query)))
			.list();

		return new HelpView(ingredientId, head.name(), head.builtIn(), head.inGuide(), head.description(), head.aisle(),
				head.reviewedOn(), cupboard.contains(ingredientId), suggestion, bought, stocked, links,
				swaps(householdId, ingredientId, recipeId, cupboard), askedOn(householdId, ingredientId, "swaps"),
				aiPlaces(householdId, ingredientId));
	}

	/** When AI was last asked about it, if that answer is still reused. */
	private LocalDate askedOn(UUID householdId, UUID ingredientId, String kind) {
		return jdbc.sql("""
				select created_at from ai_answer
				where household_id = :household and ingredient_id = :id and kind = :kind and created_at > :since
				""").param("household", householdId).param("id", ingredientId).param("kind", kind)
			.param("since", Timestamp.from(clock.instant().minus(IngredientIdeas.REUSE_FOR)))
			.query((rs, n) -> LocalDate.ofInstant(rs.getTimestamp(1).toInstant(), ZoneOffset.UTC))
			.optional().orElse(null);
	}

	private AiPlacesView aiPlaces(UUID householdId, UUID ingredientId) {
		LocalDate on = askedOn(householdId, ingredientId, "places");
		if (on == null) {
			return null;
		}
		String answer = jdbc.sql("select answer from ai_answer where household_id = :household and ingredient_id = :id and kind = 'places'")
			.param("household", householdId).param("id", ingredientId).query(String.class).single();
		JsonNode json = JSON.readTree(answer);
		List<AiPlaceView> places = new ArrayList<>();
		json.path("places").forEach(p -> places.add(new AiPlaceView(p.path("name").asString(),
				p.path("where").isString() ? p.path("where").asString() : null, p.path("url").asString())));
		List<SourceView> sources = new ArrayList<>();
		json.path("sources").forEach(p -> sources.add(new SourceView(p.path("title").asString(), p.path("url").asString())));
		return new AiPlacesView(places, sources, on);
	}

	/** Ranked: marked as worked, everything in the cupboard, built in, then AI. Those that didn't work are left out. */
	private List<SwapView> swaps(UUID householdId, UUID ingredientId, UUID recipeId, Set<UUID> cupboard) {
		record Row(UUID id, String name, String how, String effect, String allergen, String origin, Boolean worked,
				boolean active, UUID partId, String partName) {
		}
		List<Row> rows = jdbc.sql("""
				select s.id, s.name, s.ratio_text, s.effect, s.allergen_note, s.origin, v.worked,
				  exists (select 1 from active_swap a where a.recipe_id = :recipe and a.ingredient_id = s.ingredient_id
				    and a.substitution_id = s.id) as active,
				  p.ingredient_id as part_id, pg.name as part_name
				from substitution s
				left join substitution_verdict v on v.substitution_id = s.id and v.household_id = :household
				join substitution_part p on p.substitution_id = s.id
				join ingredient pg on pg.id = p.ingredient_id
				where s.ingredient_id = :id and (s.household_id is null or s.household_id = :household)
				  and (s.origin <> 'ai' or s.created_at > now() - interval '90 days')
				  and v.worked is not false
				order by s.position nulls last, s.created_at, s.id, p.position
				""").param("recipe", recipeId).param("household", householdId).param("id", ingredientId)
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("ratio_text"),
					rs.getString("effect"), rs.getString("allergen_note"), rs.getString("origin"),
					(Boolean) rs.getObject("worked"), rs.getBoolean("active"), rs.getObject("part_id", UUID.class),
					rs.getString("part_name")))
			.list();
		Map<UUID, List<Row>> bySwap = new LinkedHashMap<>();
		rows.forEach(r -> bySwap.computeIfAbsent(r.id(), k -> new ArrayList<>()).add(r));
		List<SwapView> out = new ArrayList<>();
		bySwap.forEach((id, parts) -> {
			Row s = parts.getFirst();
			List<String> needs = parts.stream().filter(p -> !cupboard.contains(p.partId())).map(Row::partName).distinct().toList();
			out.add(new SwapView(id, s.name(), s.how(), s.effect(), s.allergen(), s.origin(), needs.isEmpty(), needs,
					Boolean.TRUE.equals(s.worked()), s.active()));
		});
		out.sort(Comparator.comparing((SwapView v) -> !v.worked()).thenComparing(v -> !v.inCupboard())
			.thenComparing(v -> ORIGIN_ORDER.indexOf(v.origin())));
		return out;
	}

	/** Names and other names that start with, or contain, what was typed. Starting with it comes first. */
	@Transactional(readOnly = true)
	List<IngredientMatch> search(UUID householdId, String typed) {
		String q = typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT);
		if (q.isEmpty()) {
			return List.of();
		}
		String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		return jdbc.sql("""
				select g.id, g.name, g.household_id is null as built_in,
				  min(case when lower(m.n) = :q then 0 when lower(m.n) like :q || '%' then 1 else 2 end) as rank
				from ingredient g
				join (select id, name as n from ingredient
				      union all select ingredient_id, alias from ingredient_alias where household_id is null or household_id = :household) m
				  on m.id = g.id
				where (g.household_id is null or g.household_id = :household) and lower(m.n) like :like
				group by g.id, g.name, g.household_id
				order by rank, length(g.name), lower(g.name)
				limit 10
				""").param("q", q).param("like", like).param("household", householdId)
			.query((rs, n) -> new IngredientMatch(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("built_in")))
			.list();
	}

	/** "Same as another ingredient": {@code goes} becomes another name for {@code keepId}. */
	IngredientMatch merge(UUID householdId, UUID goes, UUID keepId) {
		if (goes.equals(keepId)) {
			throw ProblemException.field("keepId", "Choose a different ingredient.");
		}
		Boolean goesBuiltIn = builtIn(householdId, goes);
		Boolean keptBuiltIn = builtIn(householdId, keepId);
		if (goesBuiltIn == null || keptBuiltIn == null) {
			throw ProblemException.notFound();
		}
		if (goesBuiltIn) {
			throw new ProblemException(HttpStatus.CONFLICT, "Built-in ingredients can only be kept. Merge the other one into this.");
		}
		IngredientMerge.merge(jdbc, householdId, goes, keepId);
		String name = jdbc.sql("select name from ingredient where id = :id").param("id", keepId).query(String.class).single();
		return new IngredientMatch(keepId, name, keptBuiltIn);
	}

	void verdict(UUID householdId, UUID substitutionId, Boolean worked) {
		boolean visible = jdbc.sql("""
				select exists (select 1 from substitution where id = :id and (household_id is null or household_id = :household))
				""").param("id", substitutionId).param("household", householdId).query(Boolean.class).single();
		if (!visible) {
			throw ProblemException.notFound();
		}
		if (worked == null) {
			jdbc.sql("delete from substitution_verdict where household_id = :household and substitution_id = :id")
				.param("household", householdId).param("id", substitutionId).update();
			return;
		}
		jdbc.sql("""
				insert into substitution_verdict (household_id, substitution_id, worked) values (:household, :id, :worked)
				on conflict (household_id, substitution_id) do update set worked = excluded.worked
				""").param("household", householdId).param("id", substitutionId).param("worked", worked).update();
	}

	/** "Use this instead": for the next cook of this recipe only, and on the list now. */
	void useSwap(UUID householdId, UUID recipeId, UUID ingredientId, UUID substitutionId) {
		ownRecipe(householdId, recipeId);
		boolean fits = jdbc.sql("""
				select exists (select 1 from substitution where id = :swap and ingredient_id = :ingredient
				  and (household_id is null or household_id = :household))
				and exists (select 1 from recipe_ingredient where recipe_id = :recipe and ingredient_id = :ingredient)
				""").param("swap", substitutionId).param("ingredient", ingredientId).param("household", householdId)
			.param("recipe", recipeId).query(Boolean.class).single();
		if (!fits) {
			throw ProblemException.notFound();
		}
		jdbc.sql("""
				insert into active_swap (household_id, recipe_id, ingredient_id, substitution_id)
				values (:household, :recipe, :ingredient, :swap)
				on conflict (recipe_id, ingredient_id) do update set substitution_id = excluded.substitution_id
				""").param("household", householdId).param("recipe", recipeId).param("ingredient", ingredientId)
			.param("swap", substitutionId).update();
		list.swapChanged(householdId, recipeId, ingredientId);
	}

	void endSwap(UUID householdId, UUID recipeId, UUID ingredientId) {
		ownRecipe(householdId, recipeId);
		int deleted = jdbc.sql("delete from active_swap where recipe_id = :recipe and ingredient_id = :ingredient")
			.param("recipe", recipeId).param("ingredient", ingredientId).update();
		if (deleted > 0) {
			list.swapChanged(householdId, recipeId, ingredientId);
		}
	}

	void ownRecipe(UUID householdId, UUID recipeId) {
		boolean own = jdbc.sql("""
				select exists (select 1 from recipe where id = :id and household_id = :household and archived_at is null)
				""").param("id", recipeId).param("household", householdId).query(Boolean.class).single();
		if (!own) {
			throw ProblemException.notFound();
		}
	}

	/** Null when the household can't see it. */
	private Boolean builtIn(UUID householdId, UUID ingredientId) {
		return jdbc.sql("""
				select household_id is null from ingredient where id = :id and (household_id is null or household_id = :household)
				""").param("id", ingredientId).param("household", householdId).query(Boolean.class).optional().orElse(null);
	}
}
