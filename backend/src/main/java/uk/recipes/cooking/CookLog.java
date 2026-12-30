package uk.recipes.cooking;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import uk.recipes.cooking.CookApi.CookView;
import uk.recipes.cooking.CookApi.NextTimeNote;
import uk.recipes.cooking.CookApi.UsedSwap;
import uk.recipes.photo.PhotoView;

/**
 * Reads a recipe's cooking log, newest first. The recipe page shows it, and takes from it how many
 * times the recipe was made, the latest note and the cover photo.
 */
@Component
public class CookLog {

	/** The same order everywhere: by the day made, then by when it was logged. */
	public static final String NEWEST_FIRST = "c.cooked_on desc, c.created_at desc, c.id desc";

	/**
	 * SQL for a recipe's newest dish photo, for a recipe aliased {@code r}. It is the cover unless the user
	 * picked another.
	 */
	public static final String NEWEST_DISH_PHOTO = """
			(select p.id from photo p join cook_event c on c.id = p.cook_event_id
			 where p.recipe_id = r.id and p.kind = 'dish'
			 order by %s, p.created_at desc, p.id desc limit 1)""".formatted(NEWEST_FIRST);

	/**
	 * The photo a recipe was imported with: of the page, or the picture on its web page. It is the cover
	 * until the recipe has a dish photo.
	 */
	public static final String IMPORTED_PHOTO = """
			(select p.id from photo p where p.recipe_id = r.id and p.kind in ('source', 'web')
			 order by p.created_at desc, p.id desc limit 1)""";

	private final JdbcClient jdbc;

	CookLog(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<CookView> forRecipe(UUID recipeId) {
		record Row(UUID id, java.time.LocalDate cookedOn, Integer servings, String makeAgain, String note,
				UUID photoId, Integer width, Integer height) {
		}
		List<Row> rows = jdbc.sql("""
				select c.id, c.cooked_on, c.servings, c.make_again, c.next_time_note, p.id as photo_id, p.width, p.height
				from cook_event c
				left join photo p on p.cook_event_id = c.id and p.kind = 'dish'
				where c.recipe_id = :recipe
				order by %s, p.created_at desc, p.id desc
				""".formatted(NEWEST_FIRST))
			.param("recipe", recipeId)
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("cooked_on", java.time.LocalDate.class),
					rs.getObject("servings", Integer.class), rs.getString("make_again"), rs.getString("next_time_note"),
					rs.getObject("photo_id", UUID.class), rs.getObject("width", Integer.class),
					rs.getObject("height", Integer.class)))
			.list();

		Map<UUID, Row> cooks = new LinkedHashMap<>();
		Map<UUID, List<PhotoView>> photos = new LinkedHashMap<>();
		for (Row row : rows) {
			cooks.putIfAbsent(row.id(), row);
			List<PhotoView> list = photos.computeIfAbsent(row.id(), id -> new ArrayList<>());
			if (row.photoId() != null) {
				list.add(new PhotoView(row.photoId(), row.width(), row.height()));
			}
		}
		Map<UUID, List<UsedSwap>> swaps = new LinkedHashMap<>();
		jdbc.sql("""
				select cs.cook_event_id, s.id, s.name, g.name as instead_of, v.worked from cook_swap cs
				join cook_event c on c.id = cs.cook_event_id
				join substitution s on s.id = cs.substitution_id
				join ingredient g on g.id = cs.ingredient_id
				left join substitution_verdict v on v.substitution_id = s.id and v.household_id = c.household_id
				where c.recipe_id = :recipe order by g.name
				""").param("recipe", recipeId)
			.query(rs -> {
				swaps.computeIfAbsent(rs.getObject("cook_event_id", UUID.class), k -> new ArrayList<>())
					.add(new UsedSwap(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("instead_of"),
							(Boolean) rs.getObject("worked")));
			});
		return cooks.values().stream()
			.map(c -> new CookView(c.id(), c.cookedOn(), c.servings(), c.makeAgain(), c.note(), List.copyOf(photos.get(c.id())),
					List.copyOf(swaps.getOrDefault(c.id(), List.of()))))
			.toList();
	}

	/** The note from the newest cook that has one. */
	public static NextTimeNote latestNote(List<CookView> newestFirst) {
		return newestFirst.stream()
			.filter(c -> c.nextTimeNote() != null)
			.findFirst()
			.map(c -> new NextTimeNote(c.nextTimeNote(), c.cookedOn()))
			.orElse(null);
	}

	/** The newest dish photo, which is the cover unless another was picked. */
	public static UUID newestPhoto(List<CookView> newestFirst) {
		return newestFirst.stream()
			.flatMap(c -> c.photos().stream())
			.map(PhotoView::id)
			.findFirst()
			.orElse(null);
	}
}
