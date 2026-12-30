package uk.recipes.shopping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import uk.recipes.ingredient.IngredientCatalogue;
import uk.recipes.ingredient.IngredientLineParser;
import uk.recipes.ingredient.ParsedLine;
import uk.recipes.shopping.AmountTotals.Amount;
import uk.recipes.shopping.ShoppingApi.AddItemRequest;
import uk.recipes.shopping.ShoppingApi.AddRecipeRequest;
import uk.recipes.shopping.ShoppingApi.AddRecipeResult;
import uk.recipes.shopping.ShoppingApi.AmountView;
import uk.recipes.shopping.ShoppingApi.BatchView;
import uk.recipes.shopping.ShoppingApi.FinishResult;
import uk.recipes.shopping.ShoppingApi.ItemUpdate;
import uk.recipes.shopping.ShoppingApi.ItemView;
import uk.recipes.shopping.ShoppingApi.ListView;
import uk.recipes.shopping.ShoppingApi.PreviewLine;
import uk.recipes.shopping.ShoppingApi.PreviewRequest;
import uk.recipes.shopping.ShoppingApi.PreviewView;
import uk.recipes.web.ProblemException;

/**
 * The household's one active shopping list. Rows are merged by ingredient. Each amount remembers the batch
 * (one adding of one recipe) it came from, so removing a recipe takes away only its share.
 */
@Service
@Transactional
public class ShoppingListService {

	static final String ALREADY_ON_LIST = "This recipe is already on your list. Add another batch, or change the one there.";
	static final String STALE = "This item changed on another device. Your list has been refreshed; try again.";

	/** SQL for whether a household's ingredient keeps: its own setting, else the ingredient's. Needs :household and the ingredient as g. */
	static final String KEEPS = """
			coalesce((select st.keeps from ingredient_setting st where st.household_id = :household and st.ingredient_id = g.id), g.keeps, false)""";

	private final JdbcClient jdbc;
	private final IngredientCatalogue catalogue;
	private final IngredientLineParser parser;
	private final ShopService shops;
	private final ShopLearning learning;
	private final Clock clock;

	ShoppingListService(JdbcClient jdbc, IngredientCatalogue catalogue, IngredientLineParser parser, ShopService shops,
			ShopLearning learning, Clock clock) {
		this.jdbc = jdbc;
		this.catalogue = catalogue;
		this.parser = parser;
		this.shops = shops;
		this.learning = learning;
		this.clock = clock;
	}

	/** One thing a swap uses, such as the soy sauce in "chilli flakes, soy sauce and honey". */
	private record Part(UUID ingredientId, BigDecimal factor) {
	}

	/** A recipe's "Use this instead" choices for its next cook, by the ingredient they replace. */
	private record Swap(String name, List<Part> parts) {

		boolean allIn(Set<UUID> cupboard) {
			return parts.stream().allMatch(p -> cupboard.contains(p.ingredientId()));
		}
	}

	private record RecipeHead(String title, Integer servings) {
	}

	private record Line(UUID id, String text, String name, UUID ingredientId, BigDecimal quantity, BigDecimal quantityMax,
			String unit, boolean optional, boolean needsCheck) {

		boolean readable() {
			return ingredientId != null && !needsCheck;
		}

		/** Enough to buy: the top of a range. Lines that couldn't be read have no amount. */
		BigDecimal toBuy(BigDecimal factor) {
			BigDecimal q = quantityMax != null ? quantityMax : quantity;
			return q == null || !readable() ? null : q.multiply(factor).setScale(4, RoundingMode.HALF_UP);
		}
	}

	@Transactional(readOnly = true)
	public ListView view(UUID householdId) {
		UUID listId = existingList(householdId);
		if (listId == null) {
			return new ListView(List.of(), List.of());
		}
		return view(householdId, listId);
	}

	@Transactional(readOnly = true)
	PreviewView preview(UUID householdId, PreviewRequest input) {
		RecipeHead recipe = recipe(householdId, input.recipeId());
		UUID listId = existingList(householdId);
		Set<UUID> cupboard = cupboard(householdId);
		BigDecimal factor = factor(input.servings(), recipe.servings());
		Set<UUID> inBatch = new LinkedHashSet<>();
		if (input.batchId() != null) {
			batch(listId, input.batchId());
			BigDecimal batchFactor = jdbc.sql("select factor from shopping_batch where id = :batch")
				.param("batch", input.batchId()).query(BigDecimal.class).single();
			factor = batchFactor;
			inBatch.addAll(jdbc.sql("select line_id from shopping_item_amount where batch_id = :batch and line_id is not null")
				.param("batch", input.batchId()).query(UUID.class).list());
		}
		boolean onList = listId != null && hasBatch(listId, input.recipeId());
		Map<UUID, Swap> swaps = swaps(input.recipeId());
		List<PreviewLine> lines = new ArrayList<>();
		for (Line line : lines(input.recipeId())) {
			Swap swap = swapFor(line, swaps);
			boolean inCupboard = swap != null ? swap.allIn(cupboard)
					: line.ingredientId() != null && cupboard.contains(line.ingredientId());
			BigDecimal q = line.toBuy(factor);
			boolean chosen = input.batchId() != null ? inBatch.contains(line.id()) : oneTap(line, cupboard, swaps);
			lines.add(new PreviewLine(line.id(), line.text(), line.name(), q == null ? null : q.doubleValue(),
					line.unit(), inCupboard, line.optional(), !line.readable(), chosen, swap == null ? null : swap.name()));
		}
		return new PreviewView(input.recipeId(), recipe.title(), input.servings() != null ? input.servings() : recipe.servings(),
				onList, lines);
	}

	AddRecipeResult addRecipe(UUID householdId, AddRecipeRequest input) {
		RecipeHead recipe = recipe(householdId, input.recipeId());
		UUID listId = activeList(householdId);
		if (hasBatch(listId, input.recipeId()) && !Boolean.TRUE.equals(input.anotherBatch())) {
			throw new ProblemException(HttpStatus.CONFLICT, ALREADY_ON_LIST).with("alreadyOnList", true);
		}
		Set<UUID> cupboard = cupboard(householdId);
		Map<UUID, Swap> swaps = swaps(input.recipeId());
		List<Line> all = lines(input.recipeId());
		List<Line> chosen = input.lineIds() == null ? all.stream().filter(l -> oneTap(l, cupboard, swaps)).toList()
				: pick(all, input.lineIds());

		Integer servings = input.servings() != null ? input.servings() : recipe.servings();
		BigDecimal factor = factor(input.servings(), recipe.servings());
		UUID batchId = UUID.randomUUID();
		jdbc.sql("""
				insert into shopping_batch (id, list_id, recipe_id, servings, factor, created_at)
				values (:id, :list, :recipe, :servings, :factor, :now)
				""").param("id", batchId).param("list", listId).param("recipe", input.recipeId())
			.param("servings", servings).param("factor", factor).param("now", now()).update();
		int added = addLines(householdId, listId, batchId, input.recipeId(), chosen, factor);

		Set<String> skipped = new LinkedHashSet<>();
		if (input.lineIds() == null) {
			for (Line line : all) {
				Swap swap = swapFor(line, swaps);
				if (line.optional()) {
					continue;
				}
				if (swap != null && swap.allIn(cupboard)) {
					skipped.add(swap.name().toLowerCase(java.util.Locale.ROOT));
				}
				else if (swap == null && line.ingredientId() != null && cupboard.contains(line.ingredientId())) {
					skipped.add(ingredientName(line.ingredientId()));
				}
			}
		}
		return new AddRecipeResult(view(householdId, listId), batchId, added, List.copyOf(skipped));
	}

	/** The "What to buy" choices for one batch: its amounts are replaced by those of the lines chosen. */
	ListView changeBatch(UUID householdId, UUID batchId, List<UUID> lineIds) {
		UUID listId = existingList(householdId);
		UUID recipeId = batch(listId, batchId);
		BigDecimal factor = jdbc.sql("select factor from shopping_batch where id = :batch").param("batch", batchId)
			.query(BigDecimal.class).single();
		jdbc.sql("delete from shopping_item_amount where batch_id = :batch").param("batch", batchId).update();
		List<Line> chosen = pick(lines(recipeId), lineIds);
		if (chosen.isEmpty()) {
			jdbc.sql("delete from shopping_batch where id = :batch").param("batch", batchId).update();
		}
		else {
			addLines(householdId, listId, batchId, recipeId, chosen, factor);
		}
		dropEmptyItems(listId);
		return view(householdId, listId);
	}

	ListView removeBatch(UUID householdId, UUID batchId) {
		UUID listId = existingList(householdId);
		batch(listId, batchId);
		jdbc.sql("delete from shopping_batch where id = :batch").param("batch", batchId).update();
		dropEmptyItems(listId);
		return view(householdId, listId);
	}

	/** Typed by hand, such as "2 lemons", or an ingredient by id, such as one run out of in the cupboard. */
	public ListView addItem(UUID householdId, AddItemRequest input) {
		addRow(householdId, input, null);
		return view(householdId, activeList(householdId));
	}

	/** Where an item typed by hand went: a new row, or one already there for the same ingredient. */
	record AddedRow(UUID itemId, UUID amountId) {
	}

	/** As {@link #addItem}. A new row takes the id wanted, if given and not taken. */
	AddedRow addRow(UUID householdId, AddItemRequest input, UUID wantedId) {
		UUID ingredientId;
		BigDecimal quantity = null;
		String unit = null;
		if (input.ingredientId() != null) {
			ingredientId = input.ingredientId();
			boolean known = jdbc.sql("""
					select exists (select 1 from ingredient where id = :id and (household_id = :household or household_id is null))
					""").param("id", ingredientId).param("household", householdId).query(Boolean.class).single();
			if (!known) {
				throw ProblemException.notFound();
			}
		}
		else {
			String text = input.text() == null ? "" : input.text().strip();
			if (text.isEmpty()) {
				throw ProblemException.field("text", "Type what you need.");
			}
			ParsedLine line = parser.parse(text);
			if (line.name() != null && !line.needsCheck()) {
				ingredientId = catalogue.idFor(householdId, line.name());
				quantity = line.quantityMax() != null ? line.quantityMax() : line.quantity();
				unit = line.unit();
			}
			else {
				ingredientId = catalogue.idFor(householdId, text);
			}
		}
		UUID listId = activeList(householdId);
		UUID itemId = item(householdId, listId, ingredientId, ingredientName(ingredientId), wantedId);
		return new AddedRow(itemId, insertAmount(itemId, null, null, null, quantity, unit));
	}

	ListView updateItem(UUID householdId, UUID itemId, ItemUpdate input) {
		changeItem(householdId, itemId, input, clock.instant());
		return view(householdId, existingList(householdId));
	}

	/**
	 * A tick, a move or "keeps" on one item. With no version, as from a phone that had no signal, the change
	 * applies whatever else changed it: the last to arrive wins. A tick's purchase has the time tickedAt.
	 */
	void changeItem(UUID householdId, UUID itemId, ItemUpdate input, java.time.Instant tickedAt) {
		UUID listId = existingList(householdId);
		UUID ingredientId = itemIngredient(listId, itemId);
		if (input.shopId() != null && !shops.usable(householdId, input.shopId())) {
			throw ProblemException.field("shopId", "Choose one of your shops.");
		}
		if (input.boughtAt() != null && !shops.usable(householdId, input.boughtAt())) {
			throw ProblemException.field("boughtAt", "Choose one of your shops.");
		}
		int changed = jdbc.sql("""
				update shopping_item set version = version + 1,
				  checked_at = case when :setChecked then (case when :checked then coalesce(checked_at, :tickedAt) end) else checked_at end,
				  shop_id = coalesce(cast(:shop as uuid), shop_id),
				  shop_source = case when cast(:shop as uuid) is null then shop_source else 'chosen' end
				where id = :id and list_id = :list and (cast(:version as bigint) is null or version = :version)
				""").param("setChecked", input.checked() != null).param("checked", Boolean.TRUE.equals(input.checked()))
			.param("tickedAt", Timestamp.from(tickedAt)).param("shop", input.shopId()).param("id", itemId).param("list", listId)
			.param("version", input.version()).update();
		if (changed == 0) {
			throw new ProblemException(HttpStatus.CONFLICT, STALE);
		}
		recordPurchase(householdId, itemId, ingredientId, input);
		if (input.keeps() != null) {
			if (ingredientId == null) {
				throw ProblemException.field("keeps", "Only items the app recognises can go in the cupboard.");
			}
			jdbc.sql("""
					insert into ingredient_setting (household_id, ingredient_id, keeps) values (:household, :ingredient, :keeps)
					on conflict (household_id, ingredient_id) do update set keeps = excluded.keeps
					""").param("household", householdId).param("ingredient", ingredientId).param("keeps", input.keeps()).update();
		}
	}

	/**
	 * Ticking records a purchase at the shop being shopped at, or else the item's own shop; with neither, Finish
	 * shop asks. Unticking removes it. Moving a ticked item moves its purchase: that corrects where it was bought.
	 */
	private void recordPurchase(UUID householdId, UUID itemId, UUID ingredientId, ItemUpdate input) {
		if (ingredientId == null) {
			return;
		}
		if (Boolean.FALSE.equals(input.checked())) {
			learning.notBought(itemId);
			return;
		}
		boolean checked = jdbc.sql("select checked_at is not null from shopping_item where id = :id").param("id", itemId)
			.query(Boolean.class).single();
		if (!checked || (input.checked() == null && input.shopId() == null)) {
			return;
		}
		UUID shop = input.checked() != null && input.boughtAt() != null ? input.boughtAt()
				: jdbc.sql("select shop_id from shopping_item where id = :id").param("id", itemId)
					.query((rs, n) -> rs.getObject(1, UUID.class)).list().getFirst();
		if (shop != null) {
			learning.bought(householdId, itemId, ingredientId, shop);
		}
	}

	ListView removeItem(UUID householdId, UUID itemId) {
		removeRow(householdId, itemId);
		return view(householdId, existingList(householdId));
	}

	void removeRow(UUID householdId, UUID itemId) {
		UUID listId = existingList(householdId);
		itemIngredient(listId, itemId);
		jdbc.sql("delete from shopping_item where id = :id").param("id", itemId).update();
		dropEmptyBatches(listId);
	}

	/** Takes off one amount typed by hand, such as what a phone added to a row already there. */
	void removeAmount(UUID householdId, UUID itemId, UUID amountId) {
		UUID listId = existingList(householdId);
		itemIngredient(listId, itemId);
		jdbc.sql("delete from shopping_item_amount where id = :amount and item_id = :item")
			.param("amount", amountId).param("item", itemId).update();
		dropEmptyItems(listId);
		dropEmptyBatches(listId);
	}

	/**
	 * Clears ticked items. Those that keep go into the cupboard. Ticked items with no purchase, because they had
	 * no shop, are recorded at the shop given for them: the answer to "Where did you get these?".
	 */
	FinishResult finish(UUID householdId, Map<UUID, UUID> shopsForItems) {
		return finish(householdId, shopsForItems, null);
	}

	/**
	 * With only, clears just those of them still ticked: a phone that finished with no signal clears what was
	 * ticked on it, not what another device ticked since.
	 */
	FinishResult finish(UUID householdId, Map<UUID, UUID> shopsForItems, Set<UUID> only) {
		UUID listId = existingList(householdId);
		if (listId == null) {
			return new FinishResult(new ListView(List.of(), List.of()), 0, List.of());
		}
		for (Map.Entry<UUID, UUID> given : shopsForItems.entrySet()) {
			if (given.getValue() == null) {
				continue;
			}
			if (!shops.usable(householdId, given.getValue())) {
				throw ProblemException.field("shops", "Choose one of your shops.");
			}
			if (only != null && !only.contains(given.getKey())) {
				continue;
			}
			UUID ingredientId = itemIngredient(listId, given.getKey());
			boolean recorded = jdbc.sql("select exists (select 1 from purchase where shopping_item_id = :item)")
				.param("item", given.getKey()).query(Boolean.class).single();
			if (ingredientId != null && !recorded) {
				learning.bought(householdId, given.getKey(), ingredientId, given.getValue());
			}
		}
		List<String> toCupboard = jdbc.sql("""
				insert into cupboard_item (household_id, ingredient_id)
				select :household, g.id from shopping_item i join ingredient g on g.id = i.ingredient_id
				where i.list_id = :list and i.checked_at is not null and %s and (:all or i.id in (:only))
				on conflict do nothing
				returning (select name from ingredient where id = ingredient_id)
				""".formatted(KEEPS)).param("household", householdId).param("list", listId)
			.param("all", only == null).param("only", onlyIds(only)).query(String.class).list();
		int cleared = jdbc.sql("delete from shopping_item i where list_id = :list and checked_at is not null and (:all or i.id in (:only))")
			.param("list", listId).param("all", only == null).param("only", onlyIds(only)).update();
		dropEmptyBatches(listId);
		return new FinishResult(view(householdId, listId), cleared, toCupboard.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList());
	}

	// --- list rows

	/** A line with a swap for this cook puts what the swap uses on the list, leaving out what's in the cupboard. */
	private int addLines(UUID householdId, UUID listId, UUID batchId, UUID recipeId, List<Line> lines, BigDecimal factor) {
		Map<UUID, Swap> swaps = swaps(recipeId);
		Set<UUID> cupboard = swaps.isEmpty() ? Set.of() : cupboard(householdId);
		Set<UUID> touched = new LinkedHashSet<>();
		for (Line line : lines) {
			Swap swap = swapFor(line, swaps);
			if (swap != null) {
				BigDecimal q = line.toBuy(factor);
				for (Part part : swap.parts()) {
					if (cupboard.contains(part.ingredientId())) {
						continue;
					}
					UUID itemId = item(householdId, listId, part.ingredientId(), ingredientName(part.ingredientId()));
					boolean scaled = q != null && part.factor() != null;
					insertAmount(itemId, batchId, recipeId, line.id(),
							scaled ? q.multiply(part.factor()).setScale(4, RoundingMode.HALF_UP) : null, scaled ? line.unit() : null);
					touched.add(itemId);
				}
				continue;
			}
			UUID itemId = line.readable() ? item(householdId, listId, line.ingredientId(), ingredientName(line.ingredientId()))
					: newItem(householdId, listId, null, line.text());
			insertAmount(itemId, batchId, recipeId, line.id(), line.toBuy(factor), line.readable() ? line.unit() : null);
			touched.add(itemId);
		}
		return touched.size();
	}

	/**
	 * After "Use this instead", or going back, each batch of the recipe on the list takes the line out and puts it
	 * back as one tap would, so the list matches. The recipe itself is unchanged.
	 */
	public void swapChanged(UUID householdId, UUID recipeId, UUID ingredientId) {
		UUID listId = existingList(householdId);
		if (listId == null) {
			return;
		}
		List<UUID> batches = jdbc.sql("select id from shopping_batch where list_id = :list and recipe_id = :recipe")
			.param("list", listId).param("recipe", recipeId).query(UUID.class).list();
		if (batches.isEmpty()) {
			return;
		}
		List<Line> affected = lines(recipeId).stream().filter(l -> ingredientId.equals(l.ingredientId())).toList();
		Set<UUID> cupboard = cupboard(householdId);
		Map<UUID, Swap> swaps = swaps(recipeId);
		List<Line> wanted = affected.stream().filter(l -> oneTap(l, cupboard, swaps)).toList();
		for (UUID batchId : batches) {
			BigDecimal factor = jdbc.sql("select factor from shopping_batch where id = :batch").param("batch", batchId)
				.query(BigDecimal.class).single();
			for (Line line : affected) {
				jdbc.sql("delete from shopping_item_amount where batch_id = :batch and line_id = :line")
					.param("batch", batchId).param("line", line.id()).update();
			}
			addLines(householdId, listId, batchId, recipeId, wanted, factor);
		}
		dropEmptyItems(listId);
		dropEmptyBatches(listId);
	}

	/** The row for an ingredient, made if needed. Adding more to a ticked row unticks it: there's more to buy. */
	private UUID item(UUID householdId, UUID listId, UUID ingredientId, String name) {
		return item(householdId, listId, ingredientId, name, null);
	}

	private UUID item(UUID householdId, UUID listId, UUID ingredientId, String name, UUID wantedId) {
		UUID existing = jdbc.sql("select id from shopping_item where list_id = :list and ingredient_id = :ingredient")
			.param("list", listId).param("ingredient", ingredientId).query(UUID.class).optional().orElse(null);
		if (existing != null) {
			int unticked = jdbc.sql("""
					update shopping_item set checked_at = null, version = version + 1
					where id = :id and checked_at is not null
					""").param("id", existing).update();
			if (unticked > 0) {
				learning.keepPurchase(existing);
			}
			return existing;
		}
		return newItem(householdId, listId, ingredientId, name, wantedId);
	}

	/** A new row goes under the shop the app has learned for it, or the one pinned. */
	private UUID newItem(UUID householdId, UUID listId, UUID ingredientId, String name) {
		return newItem(householdId, listId, ingredientId, name, null);
	}

	/** wantedId is the phone's id for an item added with no signal. Any household could send it, so a taken id isn't used. */
	private UUID newItem(UUID householdId, UUID listId, UUID ingredientId, String name, UUID wantedId) {
		boolean free = wantedId != null && !jdbc.sql("select exists (select 1 from shopping_item where id = :id)")
			.param("id", wantedId).query(Boolean.class).single();
		UUID id = free ? wantedId : UUID.randomUUID();
		var suggestion = ingredientId == null ? java.util.Optional.<ShopScores.Suggestion>empty()
				: learning.suggest(householdId, ingredientId);
		jdbc.sql("""
				insert into shopping_item (id, list_id, ingredient_id, name, shop_id, shop_source, created_at)
				values (:id, :list, :ingredient, :name, :shop, :source, :now)
				""").param("id", id).param("list", listId).param("ingredient", ingredientId).param("name", name)
			.param("shop", suggestion.map(ShopScores.Suggestion::shopId).orElse(null))
			.param("source", suggestion.map(s -> s.pinned() ? "pinned" : "learned").orElse(null))
			.param("now", now()).update();
		return id;
	}

	private UUID insertAmount(UUID itemId, UUID batchId, UUID recipeId, UUID lineId, BigDecimal quantity, String unit) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				insert into shopping_item_amount (id, item_id, batch_id, recipe_id, line_id, quantity, unit, created_at)
				values (:id, :item, :batch, :recipe, :line, :quantity, :unit, :now)
				""").param("id", id).param("item", itemId).param("batch", batchId).param("recipe", recipeId)
			.param("line", lineId).param("quantity", quantity).param("unit", unit).param("now", now()).update();
		return id;
	}

	/** "in (:only)" needs at least one value; with all items, or none, it isn't used. */
	private static List<UUID> onlyIds(Set<UUID> only) {
		return only == null || only.isEmpty() ? List.of(new UUID(0, 0)) : List.copyOf(only);
	}

	private void dropEmptyItems(UUID listId) {
		jdbc.sql("""
				delete from shopping_item i where i.list_id = :list
				and not exists (select 1 from shopping_item_amount a where a.item_id = i.id)
				""").param("list", listId).update();
	}

	private void dropEmptyBatches(UUID listId) {
		jdbc.sql("""
				delete from shopping_batch b where b.list_id = :list
				and not exists (select 1 from shopping_item_amount a where a.batch_id = b.id)
				""").param("list", listId).update();
	}

	// --- reading

	private ListView view(UUID householdId, UUID listId) {
		record Part(UUID itemId, BigDecimal quantity, String unit, String title) {
		}
		List<Part> parts = jdbc.sql("""
				select a.item_id, a.quantity, a.unit, r.title from shopping_item_amount a
				join shopping_item i on i.id = a.item_id
				left join recipe r on r.id = a.recipe_id
				where i.list_id = :list order by a.created_at, a.id
				""").param("list", listId)
			.query((rs, n) -> new Part(rs.getObject("item_id", UUID.class), rs.getBigDecimal("quantity"),
					rs.getString("unit"), rs.getString("title")))
			.list();
		Map<UUID, List<Part>> byItem = new LinkedHashMap<>();
		parts.forEach(p -> byItem.computeIfAbsent(p.itemId(), k -> new ArrayList<>()).add(p));

		List<ItemView> items = jdbc.sql("""
				select i.id, i.name, i.ingredient_id, i.shop_id, s.name as shop_name, i.checked_at, i.version,
				  %s as keeps,
				  exists (select 1 from purchase p where p.shopping_item_id = i.id) as recorded,
				  case when i.shop_id is null then array(
				    select gs.name from ingredient_guide_shop gg join shop gs on gs.id = gg.shop_id
				    left join household_shop hs on hs.household_id = :household and hs.shop_id = gg.shop_id and hs.enabled
				    where gg.ingredient_id = i.ingredient_id order by hs.shop_id is null, hs.position, gg.position limit 2
				  ) end as try_at
				from shopping_item i
				left join ingredient g on g.id = i.ingredient_id
				left join shop s on s.id = i.shop_id
				where i.list_id = :list order by i.created_at, i.id
				""".formatted(KEEPS)).param("list", listId).param("household", householdId)
			.query((rs, n) -> {
				UUID id = rs.getObject("id", UUID.class);
				List<Part> mine = byItem.getOrDefault(id, List.of());
				List<AmountView> amounts = AmountTotals.total(mine.stream().map(p -> new Amount(p.quantity(), p.unit())).toList())
					.stream().map(t -> new AmountView(t.quantity().doubleValue(), t.unit())).toList();
				List<String> titles = mine.stream().map(Part::title).filter(java.util.Objects::nonNull).distinct().toList();
				return new ItemView(id, rs.getString("name"), rs.getObject("ingredient_id", UUID.class), amounts, titles,
						rs.getObject("shop_id", UUID.class), rs.getString("shop_name"), rs.getTimestamp("checked_at") != null,
						rs.getBoolean("recorded"), rs.getBoolean("keeps"), rs.getLong("version"), tryAt(rs.getArray("try_at")));
			})
			.list();
		List<BatchView> batches = jdbc.sql("""
				select b.id, b.recipe_id, r.title, b.servings from shopping_batch b join recipe r on r.id = b.recipe_id
				where b.list_id = :list order by b.created_at, b.id
				""").param("list", listId)
			.query((rs, n) -> new BatchView(rs.getObject("id", UUID.class), rs.getObject("recipe_id", UUID.class),
					rs.getString("title"), rs.getObject("servings", Integer.class)))
			.list();
		return new ListView(items, batches);
	}

	private static List<String> tryAt(java.sql.Array array) throws java.sql.SQLException {
		return array == null ? List.of() : List.of((String[]) array.getArray());
	}

	private UUID existingList(UUID householdId) {
		return jdbc.sql("select id from shopping_list where household_id = :household and status = 'active'")
			.param("household", householdId).query(UUID.class).optional().orElse(null);
	}

	private UUID activeList(UUID householdId) {
		UUID existing = existingList(householdId);
		if (existing != null) {
			return existing;
		}
		jdbc.sql("""
				insert into shopping_list (id, household_id, status, created_at) values (:id, :household, 'active', :now)
				on conflict (household_id) where status = 'active' do nothing
				""").param("id", UUID.randomUUID()).param("household", householdId).param("now", now()).update();
		return existingList(householdId);
	}

	/** The batch's recipe, if the batch is on this household's list. */
	private UUID batch(UUID listId, UUID batchId) {
		if (listId == null) {
			throw ProblemException.notFound();
		}
		return jdbc.sql("select recipe_id from shopping_batch where id = :batch and list_id = :list")
			.param("batch", batchId).param("list", listId).query(UUID.class).optional()
			.orElseThrow(ProblemException::notFound);
	}

	/** The item's ingredient (null for a line that couldn't be read), if the item is on this list. */
	private UUID itemIngredient(UUID listId, UUID itemId) {
		if (listId == null) {
			throw ProblemException.notFound();
		}
		List<UUID> found = jdbc.sql("select ingredient_id from shopping_item where id = :id and list_id = :list")
			.param("id", itemId).param("list", listId).query((rs, n) -> rs.getObject(1, UUID.class)).list();
		if (found.isEmpty()) {
			throw ProblemException.notFound();
		}
		return found.getFirst();
	}

	private boolean hasBatch(UUID listId, UUID recipeId) {
		return jdbc.sql("select exists (select 1 from shopping_batch where list_id = :list and recipe_id = :recipe)")
			.param("list", listId).param("recipe", recipeId).query(Boolean.class).single();
	}

	private RecipeHead recipe(UUID householdId, UUID recipeId) {
		return jdbc.sql("select title, servings from recipe where id = :id and household_id = :household and archived_at is null")
			.param("id", recipeId).param("household", householdId)
			.query((rs, n) -> new RecipeHead(rs.getString("title"), rs.getObject("servings", Integer.class)))
			.optional().orElseThrow(ProblemException::notFound);
	}

	private List<Line> lines(UUID recipeId) {
		return jdbc.sql("""
				select id, raw_text, name, ingredient_id, quantity, quantity_max, unit, optional, needs_check
				from recipe_ingredient where recipe_id = :recipe order by position
				""").param("recipe", recipeId)
			.query((rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getString("raw_text"), rs.getString("name"),
					rs.getObject("ingredient_id", UUID.class), rs.getBigDecimal("quantity"), rs.getBigDecimal("quantity_max"),
					rs.getString("unit"), rs.getBoolean("optional"), rs.getBoolean("needs_check")))
			.list();
	}

	private static List<Line> pick(List<Line> all, List<UUID> lineIds) {
		Set<UUID> wanted = new LinkedHashSet<>(lineIds);
		List<Line> chosen = all.stream().filter(l -> wanted.contains(l.id())).toList();
		if (chosen.size() != wanted.size()) {
			throw ProblemException.field("lineIds", "Choose lines from this recipe.");
		}
		return chosen;
	}

	/**
	 * One tap adds every line that isn't optional and isn't in the cupboard. Lines that couldn't be read go on. A
	 * swapped line goes on if the swap needs anything the cupboard hasn't got.
	 */
	private static boolean oneTap(Line line, Set<UUID> cupboard, Map<UUID, Swap> swaps) {
		if (line.optional()) {
			return false;
		}
		Swap swap = swapFor(line, swaps);
		if (swap != null) {
			return !swap.allIn(cupboard);
		}
		return line.ingredientId() == null || !cupboard.contains(line.ingredientId());
	}

	private static Swap swapFor(Line line, Map<UUID, Swap> swaps) {
		return line.readable() ? swaps.get(line.ingredientId()) : null;
	}

	private Map<UUID, Swap> swaps(UUID recipeId) {
		record Row(UUID ingredientId, String name, UUID partId, BigDecimal factor) {
		}
		List<Row> rows = jdbc.sql("""
				select a.ingredient_id, s.name, p.ingredient_id as part_id, p.factor from active_swap a
				join substitution s on s.id = a.substitution_id
				join substitution_part p on p.substitution_id = s.id
				where a.recipe_id = :recipe order by a.ingredient_id, p.position
				""").param("recipe", recipeId)
			.query((rs, n) -> new Row(rs.getObject("ingredient_id", UUID.class), rs.getString("name"),
					rs.getObject("part_id", UUID.class), rs.getBigDecimal("factor")))
			.list();
		Map<UUID, Swap> out = new LinkedHashMap<>();
		for (Row row : rows) {
			out.computeIfAbsent(row.ingredientId(), k -> new Swap(row.name(), new ArrayList<>()))
				.parts().add(new Part(row.partId(), row.factor()));
		}
		return out;
	}

	private Set<UUID> cupboard(UUID householdId) {
		return new LinkedHashSet<>(jdbc.sql("select ingredient_id from cupboard_item where household_id = :household")
			.param("household", householdId).query(UUID.class).list());
	}

	private String ingredientName(UUID ingredientId) {
		return jdbc.sql("select name from ingredient where id = :id").param("id", ingredientId).query(String.class).single();
	}

	private static BigDecimal factor(Integer servings, Integer recipeServings) {
		if (servings == null || recipeServings == null || recipeServings == 0) {
			return BigDecimal.ONE;
		}
		return BigDecimal.valueOf(servings).divide(BigDecimal.valueOf(recipeServings), 6, RoundingMode.HALF_UP);
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}
}
