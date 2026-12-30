package uk.recipes.cooking;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import uk.recipes.cooking.CookApi.CookRequest;
import uk.recipes.cooking.CookApi.CookUpdate;
import uk.recipes.cooking.CookApi.CookView;
import uk.recipes.photo.PhotoService;
import uk.recipes.web.ProblemException;

/** Logging a cook: "I made this", then the date, "make it again" and the note can be changed. */
@Service
@Transactional
class CookService {

	/** The app is for UK shops and cooks, so "today" is the UK's when the app doesn't send its own date. */
	static final ZoneId HOME = ZoneId.of("Europe/London");
	static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);

	private final JdbcClient jdbc;
	private final CookLog log;
	private final PhotoService photos;
	private final Clock clock;

	CookService(JdbcClient jdbc, CookLog log, PhotoService photos, Clock clock) {
		this.jdbc = jdbc;
		this.log = log;
		this.photos = photos;
		this.clock = clock;
	}

	CookView create(UUID householdId, UUID recipeId, CookRequest input) {
		boolean live = jdbc.sql("""
				select exists (select 1 from recipe where id = :recipe and household_id = :household and archived_at is null)
				""").param("recipe", recipeId).param("household", householdId).query(Boolean.class).single();
		if (!live) {
			throw ProblemException.notFound();
		}
		LocalDate cookedOn = input == null || input.cookedOn() == null ? LocalDate.now(clock.withZone(HOME)) : checked(input.cookedOn());
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				insert into cook_event (id, household_id, recipe_id, cooked_on, servings, created_at)
				values (:id, :household, :recipe, :cookedOn, :servings, :now)
				""").param("id", id).param("household", householdId).param("recipe", recipeId)
			.param("cookedOn", cookedOn).param("servings", input == null ? null : input.servings())
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.update();
		// "Use this instead" was for this cook. It ends now, and the cook remembers it for "Did it work?".
		jdbc.sql("""
				insert into cook_swap (cook_event_id, ingredient_id, substitution_id)
				select :cook, ingredient_id, substitution_id from active_swap where recipe_id = :recipe
				""").param("cook", id).param("recipe", recipeId).update();
		jdbc.sql("delete from active_swap where recipe_id = :recipe").param("recipe", recipeId).update();
		return find(householdId, id);
	}

	CookView update(UUID householdId, UUID cookId, CookUpdate input) {
		int changed = jdbc.sql("""
				update cook_event c set cooked_on = :cookedOn, make_again = :makeAgain, next_time_note = :note
				from recipe r
				where c.id = :id and c.household_id = :household and r.id = c.recipe_id and r.archived_at is null
				""").param("cookedOn", checked(input.cookedOn())).param("makeAgain", input.makeAgain())
			.param("note", blankToNull(input.nextTimeNote()))
			.param("id", cookId).param("household", householdId)
			.update();
		if (changed == 0) {
			throw ProblemException.notFound();
		}
		return find(householdId, cookId);
	}

	/** Takes its photos with it. */
	void delete(UUID householdId, UUID cookId) {
		photos.forgetPhotosOfCook(householdId, cookId);
		int deleted = jdbc.sql("delete from cook_event where id = :id and household_id = :household")
			.param("id", cookId).param("household", householdId).update();
		if (deleted == 0) {
			throw ProblemException.notFound();
		}
	}

	private CookView find(UUID householdId, UUID cookId) {
		UUID recipeId = jdbc.sql("select recipe_id from cook_event where id = :id and household_id = :household")
			.param("id", cookId).param("household", householdId)
			.query(UUID.class).optional().orElseThrow(ProblemException::notFound);
		return log.forRecipe(recipeId).stream().filter(c -> c.id().equals(cookId)).findFirst()
			.orElseThrow(ProblemException::notFound);
	}

	/** A phone a few hours ahead of the UK can be on tomorrow already, so one day's grace. */
	private LocalDate checked(LocalDate date) {
		if (date.isAfter(LocalDate.now(clock.withZone(HOME)).plusDays(1))) {
			throw ProblemException.field("cookedOn", "That date hasn’t happened yet.");
		}
		if (date.isBefore(EARLIEST)) {
			throw ProblemException.field("cookedOn", "Choose a date after 1900.");
		}
		return date;
	}

	private static String blankToNull(String text) {
		return text == null || text.isBlank() ? null : text.strip();
	}
}
