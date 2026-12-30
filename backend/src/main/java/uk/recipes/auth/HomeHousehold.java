package uk.recipes.auth;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The one household this app serves. All recipes, the list and the cupboard belong to it; the database keeps
 * the household_id columns so built-in rows (with none) stay apart from the household's own.
 */
@Component
public class HomeHousehold {

	private final JdbcClient jdbc;
	private volatile UUID id;

	HomeHousehold(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public UUID id() {
		UUID known = id;
		if (known == null) {
			// Migration V12 makes sure there is exactly one.
			known = jdbc.sql("select id from household").query(UUID.class).single();
			id = known;
		}
		return known;
	}
}
