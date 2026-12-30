package uk.recipes;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;

import uk.recipes.auth.HomeHousehold;
import uk.recipes.web.AttemptLimiter;

/**
 * Gives each test an empty household, as a fresh sign-up used to: everything the household owns is deleted
 * (the foreign keys cascade), and the household comes back with the same id and no PIN.
 */
public final class TestHome {

	private final JdbcClient jdbc;
	private final HomeHousehold home;
	private final List<AttemptLimiter> limiters;

	TestHome(JdbcClient jdbc, HomeHousehold home, List<AttemptLimiter> limiters) {
		this.jdbc = jdbc;
		this.home = home;
		this.limiters = limiters;
	}

	public void reset() {
		// Recipe lines and list items point at ingredients without cascading, so they go first.
		jdbc.sql("delete from recipe").update();
		jdbc.sql("delete from shopping_list").update();
		jdbc.sql("delete from household where id = :id").param("id", home.id()).update();
		jdbc.sql("insert into household (id, name) values (:id, 'Home')").param("id", home.id()).update();
		jdbc.sql("delete from spring_session").update();
		limiters.forEach(AttemptLimiter::clear);
	}

	/** Empties the household, then gives a browser unlocked with {@link ApiClient#PIN}. */
	public ApiClient resetAndUnlock(int port) {
		reset();
		return ApiClient.unlocked(port);
	}
}
