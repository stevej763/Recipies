package uk.recipes.ingredient;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Makes one ingredient out of two, such as "scallions" and "spring onions". Everything that named the one
 * that goes (recipe lines, list items, purchases, pins, the cupboard, swaps) moves to the one that is kept,
 * and the name that went becomes another name for it. Only a household's own ingredient can go.
 */
final class IngredientMerge {

	private IngredientMerge() {
	}

	static void merge(JdbcClient jdbc, UUID householdId, UUID goes, UUID kept) {
		var sql = new Object() {
			void run(String statement) {
				jdbc.sql(statement).param("goes", goes).param("kept", kept).param("household", householdId).update();
			}
		};
		sql.run("update recipe_ingredient set ingredient_id = :kept where ingredient_id = :goes");

		// The list: where both are on the same list, the kept row takes the other's amounts.
		sql.run("""
				update shopping_item_amount a set item_id = k.id
				from shopping_item g join shopping_item k on k.list_id = g.list_id and k.ingredient_id = :kept
				where a.item_id = g.id and g.ingredient_id = :goes""");
		sql.run("""
				update shopping_item k set version = k.version + 1
				where k.ingredient_id = :kept and exists (select 1 from shopping_item g where g.list_id = k.list_id and g.ingredient_id = :goes)""");
		sql.run("""
				delete from shopping_item g using shopping_item k
				where g.ingredient_id = :goes and k.list_id = g.list_id and k.ingredient_id = :kept""");
		sql.run("""
				update shopping_item set ingredient_id = :kept, name = (select name from ingredient where id = :kept), version = version + 1
				where ingredient_id = :goes""");

		sql.run("update purchase set ingredient_id = :kept where ingredient_id = :goes");
		sql.run("""
				insert into shop_pin (household_id, ingredient_id, shop_id)
				select household_id, :kept, shop_id from shop_pin where ingredient_id = :goes
				on conflict do nothing""");
		sql.run("""
				insert into cupboard_item (household_id, ingredient_id, always_have, created_at)
				select household_id, :kept, always_have, created_at from cupboard_item where ingredient_id = :goes
				on conflict (household_id, ingredient_id) do update set always_have = cupboard_item.always_have or excluded.always_have""");
		sql.run("""
				insert into ingredient_setting (household_id, ingredient_id, keeps)
				select household_id, :kept, keeps from ingredient_setting where ingredient_id = :goes
				on conflict do nothing""");

		// The household's own swaps for it, unless the kept one already has one of that name.
		sql.run("""
				delete from substitution s where s.ingredient_id = :goes and exists (
				  select 1 from substitution k where k.ingredient_id = :kept and k.household_id is not distinct from s.household_id
				  and lower(k.name) = lower(s.name))""");
		sql.run("update substitution set ingredient_id = :kept where ingredient_id = :goes");
		sql.run("update substitution_part set ingredient_id = :kept where ingredient_id = :goes");
		sql.run("""
				insert into active_swap (household_id, recipe_id, ingredient_id, substitution_id)
				select household_id, recipe_id, :kept, substitution_id from active_swap where ingredient_id = :goes
				on conflict do nothing""");
		sql.run("""
				insert into cook_swap (cook_event_id, ingredient_id, substitution_id)
				select cook_event_id, :kept, substitution_id from cook_swap where ingredient_id = :goes
				on conflict do nothing""");

		sql.run("update ingredient_alias set ingredient_id = :kept where ingredient_id = :goes");
		sql.run("""
				insert into ingredient_alias (id, ingredient_id, household_id, alias)
				select gen_random_uuid(), :kept, :household, name from ingredient where id = :goes
				on conflict do nothing""");
		// Whatever didn't move (a duplicate pin, cupboard row, setting or swap) goes with it.
		sql.run("delete from ingredient where id = :goes and household_id = :household");
	}
}
