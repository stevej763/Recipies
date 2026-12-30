package uk.recipes.shopping;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import uk.recipes.ingredient.IngredientCatalogue;
import uk.recipes.shopping.ShoppingApi.AddItemRequest;
import uk.recipes.shopping.ShoppingApi.CupboardItemView;
import uk.recipes.web.ProblemException;

/** Things the household usually has in. They stay off the list when a recipe is added. */
@Service
@Transactional
class CupboardService {

	private final JdbcClient jdbc;
	private final IngredientCatalogue catalogue;
	private final ShoppingListService list;

	CupboardService(JdbcClient jdbc, IngredientCatalogue catalogue, ShoppingListService list) {
		this.jdbc = jdbc;
		this.catalogue = catalogue;
		this.list = list;
	}

	@Transactional(readOnly = true)
	List<CupboardItemView> items(UUID householdId) {
		return jdbc.sql("""
				select g.id, g.name, c.always_have from cupboard_item c join ingredient g on g.id = c.ingredient_id
				where c.household_id = :household order by lower(g.name)
				""").param("household", householdId)
			.query((rs, n) -> new CupboardItemView(rs.getObject("id", UUID.class), rs.getString("name"),
					rs.getBoolean("always_have")))
			.list();
	}

	List<CupboardItemView> add(UUID householdId, String typed) {
		String name = typed == null ? "" : typed.strip().replaceAll("\\s+", " ");
		if (name.isEmpty()) {
			throw ProblemException.field("name", "Type what you have in.");
		}
		UUID ingredientId = catalogue.idFor(householdId, name);
		jdbc.sql("insert into cupboard_item (household_id, ingredient_id) values (:household, :ingredient) on conflict do nothing")
			.param("household", householdId).param("ingredient", ingredientId).update();
		return items(householdId);
	}

	List<CupboardItemView> setAlwaysHave(UUID householdId, UUID ingredientId, boolean alwaysHave) {
		int changed = jdbc.sql("""
				update cupboard_item set always_have = :always where household_id = :household and ingredient_id = :ingredient
				""").param("always", alwaysHave).param("household", householdId).param("ingredient", ingredientId).update();
		if (changed == 0) {
			throw ProblemException.notFound();
		}
		return items(householdId);
	}

	/** "Run out" takes it out of the cupboard and, when asked, puts it on the list. */
	List<CupboardItemView> remove(UUID householdId, UUID ingredientId, boolean addToList) {
		int changed = jdbc.sql("delete from cupboard_item where household_id = :household and ingredient_id = :ingredient")
			.param("household", householdId).param("ingredient", ingredientId).update();
		if (changed == 0) {
			throw ProblemException.notFound();
		}
		if (addToList) {
			list.addItem(householdId, new AddItemRequest(null, ingredientId));
		}
		return items(householdId);
	}
}
