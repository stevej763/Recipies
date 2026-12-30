package uk.recipes.recipe;

import java.sql.Array;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import uk.recipes.cooking.CookLog;
import uk.recipes.recipe.RecipeApi.RecipeSummary;
import uk.recipes.recipe.RecipeApi.Show;

/**
 * The Recipes screen: a household's recipes, newest first, matching every word searched for in the
 * title, an ingredient line or a tag. Plain SQL, as the plan asks for search.
 */
@Component
class RecipeSearch {

	static final int MAX_WORDS = 8;

	private final JdbcClient jdbc;

	RecipeSearch(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<RecipeSummary> find(UUID householdId, String query, Show show) {
		List<String> words = words(query);
		StringBuilder sql = new StringBuilder("""
				select * from (
				  select r.id, r.title, r.prep_minutes, r.cook_minutes, r.created_at,
				    (select count(*) from recipe_ingredient i where i.recipe_id = r.id and not i.optional
				       and (i.ingredient_id is null or i.needs_check or not exists (select 1 from cupboard_item c
				            where c.household_id = r.household_id and c.ingredient_id = i.ingredient_id))) as to_buy,
				    exists (select 1 from shopping_batch b join shopping_list l on l.id = b.list_id
				            where b.recipe_id = r.id and l.status = 'active') as on_list,
				    (select count(*) from cook_event c where c.recipe_id = r.id) as times_made,
				    (select max(c.cooked_on) from cook_event c where c.recipe_id = r.id) as last_made_on,
				    coalesce(r.cover_photo_id, %s, %s) as cover_photo_id,
				    array(select t.name from recipe_tag rt join tag t on t.id = rt.tag_id
				          where rt.recipe_id = r.id order by lower(t.name)) as tags
				  from recipe r
				  where r.household_id = :household and r.archived_at is null
				""".formatted(CookLog.NEWEST_DISH_PHOTO, CookLog.IMPORTED_PHOTO));
		for (int i = 0; i < words.size(); i++) {
			String p = ":w" + i;
			sql.append("""
					    and (r.title ilike %1$s
					      or exists (select 1 from recipe_ingredient i where i.recipe_id = r.id and i.raw_text ilike %1$s)
					      or exists (select 1 from recipe_tag rt join tag t on t.id = rt.tag_id
					                 where rt.recipe_id = r.id and t.name ilike %1$s))
					""".formatted(p));
		}
		sql.append(") found\n");
		sql.append(switch (show) {
			case ALL -> "";
			case MADE -> "where times_made > 0\n";
			case NOT_MADE -> "where times_made = 0\n";
			case FEW_TO_BUY -> "where to_buy <= 4\n";
		});
		sql.append("order by created_at desc, id desc");

		var statement = jdbc.sql(sql.toString()).param("household", householdId);
		for (int i = 0; i < words.size(); i++) {
			statement = statement.param("w" + i, "%" + escapeLike(words.get(i)) + "%");
		}
		return statement.query((rs, n) -> new RecipeSummary(rs.getObject("id", UUID.class), rs.getString("title"),
				rs.getObject("prep_minutes", Integer.class), rs.getObject("cook_minutes", Integer.class),
				strings(rs.getArray("tags")), rs.getInt("to_buy"), rs.getInt("times_made"),
				rs.getObject("last_made_on", java.time.LocalDate.class), rs.getObject("cover_photo_id", UUID.class),
				rs.getBoolean("on_list")))
			.list();
	}

	static List<String> words(String query) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		List<String> words = new ArrayList<>(Arrays.asList(query.strip().split("\\s+")));
		return words.size() > MAX_WORDS ? words.subList(0, MAX_WORDS) : words;
	}

	/** Postgres's default LIKE escape is a backslash. */
	static String escapeLike(String word) {
		return word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	private static List<String> strings(Array array) throws SQLException {
		if (array == null) {
			return List.of();
		}
		return List.of((String[]) array.getArray());
	}
}
