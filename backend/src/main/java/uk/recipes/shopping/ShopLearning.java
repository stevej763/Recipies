package uk.recipes.shopping;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import uk.recipes.shopping.ShopScores.Pin;
import uk.recipes.shopping.ShopScores.Purchase;
import uk.recipes.shopping.ShopScores.Suggestion;
import uk.recipes.web.ProblemException;

/**
 * Where the household buys each ingredient, learned from what it ticks off. Only shops still in the
 * household's list count; a pinned shop always wins. See {@link ShopScores} for the scoring.
 */
@Service
@Transactional
public class ShopLearning {

	/** One shop something was bought at, for "You bought it at". */
	public record Bought(UUID shopId, String shopName, int times, LocalDate lastOn) {
	}

	private final JdbcClient jdbc;
	private final ShopService shops;
	private final Clock clock;

	ShopLearning(JdbcClient jdbc, ShopService shops, Clock clock) {
		this.jdbc = jdbc;
		this.shops = shops;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Optional<Suggestion> suggest(UUID householdId, UUID ingredientId) {
		return Optional.ofNullable(suggestAll(householdId, List.of(ingredientId)).get(ingredientId));
	}

	/** The suggestion for each of these ingredients that has one. */
	@Transactional(readOnly = true)
	public Map<UUID, Suggestion> suggestAll(UUID householdId, Collection<UUID> ingredientIds) {
		List<UUID> ids = ingredientIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
		if (ids.isEmpty()) {
			return Map.of();
		}
		Map<UUID, List<Purchase>> purchases = new HashMap<>();
		jdbc.sql("""
				select p.ingredient_id, p.shop_id, s.name, p.purchased_at from purchase p
				join shop s on s.id = p.shop_id
				join household_shop hs on hs.household_id = p.household_id and hs.shop_id = p.shop_id and hs.enabled
				where p.household_id = :household and p.ingredient_id in (:ids)
				""").param("household", householdId).param("ids", ids)
			.query(rs -> {
				purchases.computeIfAbsent(rs.getObject("ingredient_id", UUID.class), k -> new ArrayList<>())
					.add(new Purchase(rs.getObject("shop_id", UUID.class), rs.getString("name"),
							rs.getTimestamp("purchased_at").toInstant()));
			});
		Map<UUID, Pin> pins = new HashMap<>();
		jdbc.sql("""
				select sp.ingredient_id, sp.shop_id, s.name from shop_pin sp join shop s on s.id = sp.shop_id
				where sp.household_id = :household and sp.ingredient_id in (:ids)
				""").param("household", householdId).param("ids", ids)
			.query(rs -> {
				pins.put(rs.getObject("ingredient_id", UUID.class), new Pin(rs.getObject("shop_id", UUID.class), rs.getString("name")));
			});
		Map<UUID, Suggestion> out = new LinkedHashMap<>();
		for (UUID id : ids) {
			ShopScores.best(purchases.getOrDefault(id, List.of()), pins.get(id), clock.instant()).ifPresent(s -> out.put(id, s));
		}
		return out;
	}

	/** Each shop it was bought at, most recent first. Shops since removed still show: it was bought there. */
	@Transactional(readOnly = true)
	public List<Bought> history(UUID householdId, UUID ingredientId) {
		return jdbc.sql("""
				select p.shop_id, s.name, count(*) as times, max(p.purchased_at) as last_at from purchase p
				join shop s on s.id = p.shop_id
				where p.household_id = :household and p.ingredient_id = :ingredient
				group by p.shop_id, s.name order by last_at desc
				""").param("household", householdId).param("ingredient", ingredientId)
			.query((rs, n) -> new Bought(rs.getObject("shop_id", UUID.class), rs.getString("name"), rs.getInt("times"),
					rs.getTimestamp("last_at").toInstant().atZone(java.time.ZoneId.of("Europe/London")).toLocalDate()))
			.list();
	}

	/** Pinning also moves it on the list now. */
	public void pin(UUID householdId, UUID ingredientId, UUID shopId) {
		known(householdId, ingredientId);
		if (shopId == null || !shops.usable(householdId, shopId)) {
			throw ProblemException.field("shopId", "Choose one of your shops.");
		}
		jdbc.sql("""
				insert into shop_pin (household_id, ingredient_id, shop_id) values (:household, :ingredient, :shop)
				on conflict (household_id, ingredient_id) do update set shop_id = excluded.shop_id
				""").param("household", householdId).param("ingredient", ingredientId).param("shop", shopId).update();
		jdbc.sql("""
				update shopping_item i set shop_id = :shop, shop_source = 'pinned', version = version + 1
				from shopping_list l where l.id = i.list_id and l.household_id = :household and l.status = 'active'
				and i.ingredient_id = :ingredient
				""").param("shop", shopId).param("household", householdId).param("ingredient", ingredientId).update();
	}

	/** Items it put on the list go back to what was learned. */
	public void unpin(UUID householdId, UUID ingredientId) {
		known(householdId, ingredientId);
		jdbc.sql("delete from shop_pin where household_id = :household and ingredient_id = :ingredient")
			.param("household", householdId).param("ingredient", ingredientId).update();
		Optional<Suggestion> learned = suggest(householdId, ingredientId);
		jdbc.sql("""
				update shopping_item i set shop_id = :shop, shop_source = case when cast(:shop as uuid) is null then null else 'learned' end,
				  version = version + 1
				from shopping_list l where l.id = i.list_id and l.household_id = :household and l.status = 'active'
				and i.ingredient_id = :ingredient and i.shop_source = 'pinned'
				""").param("shop", learned.map(Suggestion::shopId).orElse(null)).param("household", householdId)
			.param("ingredient", ingredientId).update();
	}

	// --- purchases

	/** Records, or moves, the purchase a ticked item stands for. */
	void bought(UUID householdId, UUID itemId, UUID ingredientId, UUID shopId) {
		shops.yours(householdId); // purchases count only at the household's shops, so it needs its starting ones
		jdbc.sql("""
				insert into purchase (id, household_id, ingredient_id, shop_id, purchased_at, shopping_item_id)
				select :id, :household, :ingredient, :shop, i.checked_at, i.id from shopping_item i
				where i.id = :item and i.checked_at is not null
				on conflict (shopping_item_id) do update set shop_id = excluded.shop_id
				""").param("id", UUID.randomUUID()).param("household", householdId).param("ingredient", ingredientId)
			.param("shop", shopId).param("item", itemId).update();
	}

	/** More of it went on the list: it was still bought, so the purchase stays, but the tick no longer stands for it. */
	void keepPurchase(UUID itemId) {
		jdbc.sql("update purchase set shopping_item_id = null where shopping_item_id = :item").param("item", itemId).update();
	}

	void notBought(UUID itemId) {
		jdbc.sql("delete from purchase where shopping_item_id = :item").param("item", itemId).update();
	}

	private void known(UUID householdId, UUID ingredientId) {
		boolean known = jdbc.sql("""
				select exists (select 1 from ingredient where id = :id and (household_id = :household or household_id is null))
				""").param("id", ingredientId).param("household", householdId).query(Boolean.class).single();
		if (!known) {
			throw ProblemException.notFound();
		}
	}
}
