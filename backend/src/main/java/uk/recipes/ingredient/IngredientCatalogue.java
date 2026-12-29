package uk.recipes.ingredient;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Finds the ingredient a name refers to, or creates one for the household. Matching ignores case and
 * a simple plural, so "Onions" and "onion" are the same ingredient. Built-in ingredients have no household.
 */
@Component
public class IngredientCatalogue {

	private final JdbcClient jdbc;

	IngredientCatalogue(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public UUID idFor(UUID householdId, String name) {
		String written = name.strip();
		String exact = written.toLowerCase(Locale.ROOT);
		return find(householdId, exact).orElseGet(() -> {
			jdbc.sql("""
					insert into ingredient (id, household_id, name) values (:id, :household, :name)
					on conflict (household_id, lower(name)) do nothing""")
				.param("id", UUID.randomUUID())
				.param("household", householdId)
				.param("name", written)
				.update();
			return find(householdId, exact).orElseThrow();
		});
	}

	private Optional<UUID> find(UUID householdId, String exact) {
		return jdbc.sql("""
				select id from ingredient
				where (household_id = :household or household_id is null) and lower(name) in (:names)
				order by lower(name) = :exact desc, household_id nulls first
				limit 1""")
			.param("household", householdId)
			.param("names", List.copyOf(variants(exact)))
			.param("exact", exact)
			.query(UUID.class)
			.optional();
	}

	/** The name with its likely singular and plural forms. Wrong guesses are harmless: they just don't match. */
	static Set<String> variants(String name) {
		Set<String> names = new LinkedHashSet<>();
		names.add(name);
		if (name.endsWith("ies")) {
			names.add(name.substring(0, name.length() - 3) + "y");
		}
		else if (name.endsWith("oes") || name.endsWith("ches") || name.endsWith("shes") || name.endsWith("xes")
				|| name.endsWith("sses")) {
			names.add(name.substring(0, name.length() - 2));
		}
		else if (name.endsWith("s") && !name.endsWith("ss")) {
			names.add(name.substring(0, name.length() - 1));
		}
		else if (name.endsWith("y") && name.length() > 1 && "aeiou".indexOf(name.charAt(name.length() - 2)) < 0) {
			names.add(name.substring(0, name.length() - 1) + "ies");
		}
		else {
			names.add(name + "s");
			names.add(name + "es");
		}
		return names;
	}
}
