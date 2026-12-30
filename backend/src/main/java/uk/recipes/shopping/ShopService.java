package uk.recipes.shopping;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import uk.recipes.shopping.ShoppingApi.ShopView;
import uk.recipes.web.ProblemException;

/**
 * The shops a household uses, in its own order. A new household starts with the seven chains the design
 * shows. Adding a name that matches a built-in chain uses the chain; any other name is a local shop.
 */
@Service
@Transactional
public class ShopService {

	static final List<String> STARTING_SHOPS = List.of("Aldi", "Tesco", "Sainsbury’s", "Asda", "Morrisons", "Lidl",
			"Waitrose");

	private final JdbcClient jdbc;

	ShopService(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<ShopView> yours(UUID householdId) {
		start(householdId);
		return jdbc.sql("""
				select s.id, s.name from household_shop hs join shop s on s.id = hs.shop_id
				where hs.household_id = :household and hs.enabled
				order by hs.position, lower(s.name)
				""").param("household", householdId)
			.query((rs, n) -> new ShopView(rs.getObject("id", UUID.class), rs.getString("name")))
			.list();
	}

	List<ShopView> add(UUID householdId, String typed) {
		String name = typed == null ? "" : typed.strip().replaceAll("\\s+", " ");
		if (name.isEmpty()) {
			throw ProblemException.field("name", "Type the shop’s name.");
		}
		start(householdId);
		UUID shopId = find(householdId, name).orElseGet(() -> {
			UUID id = UUID.randomUUID();
			jdbc.sql("insert into shop (id, household_id, name, kind) values (:id, :household, :name, 'local')")
				.param("id", id).param("household", householdId).param("name", name).update();
			return id;
		});
		jdbc.sql("""
				insert into household_shop (household_id, shop_id, enabled, position)
				values (:household, :shop, true, (select coalesce(max(position), -1) + 1 from household_shop where household_id = :household))
				on conflict (household_id, shop_id) do update set enabled = true,
				  position = case when household_shop.enabled then household_shop.position else excluded.position end
				""").param("household", householdId).param("shop", shopId).update();
		return yours(householdId);
	}

	/** Moves a shop to a new place in the list, counting from 0 for the main shop. */
	List<ShopView> move(UUID householdId, UUID shopId, int position) {
		List<ShopView> shops = new java.util.ArrayList<>(yours(householdId));
		ShopView shop = shops.stream().filter(s -> s.id().equals(shopId)).findFirst()
			.orElseThrow(ProblemException::notFound);
		shops.remove(shop);
		shops.add(Math.max(0, Math.min(position, shops.size())), shop);
		for (int i = 0; i < shops.size(); i++) {
			jdbc.sql("update household_shop set position = :position where household_id = :household and shop_id = :shop")
				.param("position", i).param("household", householdId).param("shop", shops.get(i).id()).update();
		}
		return yours(householdId);
	}

	/** Removing hides the shop. Items already under it stay there. */
	List<ShopView> remove(UUID householdId, UUID shopId) {
		int changed = jdbc.sql("""
				update household_shop set enabled = false
				where household_id = :household and shop_id = :shop and enabled
				""").param("household", householdId).param("shop", shopId).update();
		if (changed == 0) {
			throw ProblemException.notFound();
		}
		return yours(householdId);
	}

	/** A shop this household may put items under: one of its own or a built-in chain. */
	boolean usable(UUID householdId, UUID shopId) {
		return jdbc.sql("select exists (select 1 from shop where id = :shop and (household_id is null or household_id = :household))")
			.param("shop", shopId).param("household", householdId).query(Boolean.class).single();
	}

	private Optional<UUID> find(UUID householdId, String name) {
		String key = key(name);
		return jdbc.sql("""
				select id, name from shop where household_id is null or household_id = :household
				order by household_id nulls first
				""").param("household", householdId)
			.query((rs, n) -> new ShopView(rs.getObject("id", UUID.class), rs.getString("name")))
			.list().stream().filter(s -> key(s.name()).equals(key)).map(ShopView::id).findFirst();
	}

	/** "sainsburys", "Sainsbury's" and "Sainsbury’s" are one shop; so are "M&S" and "M and S". */
	static String key(String name) {
		return name.toLowerCase(Locale.ROOT).replace(" and ", "&").replaceAll("[’'.\\s-]", "");
	}

	/** Gives a household the starting shops the first time it needs them. */
	private void start(UUID householdId) {
		boolean started = jdbc.sql("select exists (select 1 from household_shop where household_id = :household)")
			.param("household", householdId).query(Boolean.class).single();
		if (started) {
			return;
		}
		for (int i = 0; i < STARTING_SHOPS.size(); i++) {
			jdbc.sql("""
					insert into household_shop (household_id, shop_id, enabled, position)
					select :household, id, true, :position from shop where household_id is null and name = :name
					on conflict do nothing
					""").param("household", householdId).param("position", i).param("name", STARTING_SHOPS.get(i)).update();
		}
	}
}
