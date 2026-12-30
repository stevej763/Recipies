package uk.recipes.ingredient;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.zip.CRC32;

import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Loads the built-in guide from {@code guide/ingredient-guide.json}. It is a repeatable migration: Flyway runs
 * it after the numbered ones, and again whenever the file changes. Entries are matched by name, so swaps keep
 * their ids (and the verdicts and active swaps that point at them) from one run to the next.
 */
@Component
class IngredientGuideMigration implements JavaMigration {

	static final String FILE = "guide/ingredient-guide.json";
	/** Raise this when the loading code changes, so the guide is loaded again. */
	private static final int CODE_VERSION = 1;

	private record Use(String name, BigDecimal factor) {
	}

	private record Swap(String name, String how, String effect, String allergen, List<Use> uses) {
	}

	record Entry(String name, List<String> aliases, String description, String aisle, boolean keeps, List<String> shops,
			List<Swap> swaps, LocalDate reviewed) {
	}

	@Override
	public MigrationVersion getVersion() {
		return null;
	}

	@Override
	public String getDescription() {
		return "ingredient guide";
	}

	@Override
	public Integer getChecksum() {
		CRC32 crc = new CRC32();
		crc.update(bytes());
		crc.update(CODE_VERSION);
		return (int) crc.getValue();
	}

	@Override
	public boolean canExecuteInTransaction() {
		return true;
	}

	@Override
	public void migrate(Context context) {
		JdbcClient jdbc = JdbcClient.create(new SingleConnectionDataSource(context.getConnection(), true));
		load(jdbc, entries());
	}

	static List<Entry> entries() {
		JsonNode root = JsonMapper.builder().build().readTree(bytes());
		List<Entry> entries = new ArrayList<>();
		for (JsonNode e : root.get("entries")) {
			List<Swap> swaps = new ArrayList<>();
			for (JsonNode s : e.get("swaps")) {
				List<Use> uses = new ArrayList<>();
				for (JsonNode u : s.get("uses")) {
					if (u.isString()) {
						uses.add(new Use(u.asString(), null));
					}
					else {
						JsonNode factor = u.get("factor");
						uses.add(new Use(u.get("name").asString(), factor == null || factor.isNull() ? null : factor.decimalValue()));
					}
				}
				swaps.add(new Swap(s.get("name").asString(), s.get("how").asString(), text(s, "effect"), text(s, "allergen"), uses));
			}
			String reviewed = text(e, "reviewed");
			entries.add(new Entry(e.get("name").asString(), strings(e.get("aliases")), e.get("description").asString(),
					text(e, "aisle"), e.path("keeps").asBoolean(false), strings(e.get("shops")), swaps,
					reviewed == null ? null : LocalDate.parse(reviewed)));
		}
		return entries;
	}

	static void load(JdbcClient jdbc, List<Entry> entries) {
		Set<UUID> guided = new HashSet<>();
		List<UUID> ids = new ArrayList<>();
		for (Entry entry : entries) {
			UUID id = builtIn(jdbc, entry.name());
			jdbc.sql("update ingredient set name = :name, aisle = :aisle, keeps = :keeps where id = :id")
				.param("name", entry.name()).param("aisle", entry.aisle()).param("keeps", entry.keeps()).param("id", id).update();
			ids.add(id);
			guided.add(id);
		}
		for (int i = 0; i < entries.size(); i++) {
			Entry entry = entries.get(i);
			UUID id = ids.get(i);
			jdbc.sql("""
					insert into ingredient_guide (ingredient_id, description, aisle_hint, reviewed_on) values (:id, :description, :aisle, :reviewed)
					on conflict (ingredient_id) do update set description = excluded.description, aisle_hint = excluded.aisle_hint,
					  reviewed_on = excluded.reviewed_on
					""").param("id", id).param("description", entry.description()).param("aisle", entry.aisle())
				.param("reviewed", entry.reviewed()).update();

			jdbc.sql("delete from ingredient_guide_shop where ingredient_id = :id").param("id", id).update();
			for (int p = 0; p < entry.shops().size(); p++) {
				int changed = jdbc.sql("""
						insert into ingredient_guide_shop (ingredient_id, shop_id, position)
						select :id, id, :position from shop where household_id is null and name = :shop
						""").param("id", id).param("position", p).param("shop", entry.shops().get(p)).update();
				if (changed == 0) {
					throw new IllegalStateException(entry.name() + ": no built-in shop called " + entry.shops().get(p));
				}
			}

			jdbc.sql("delete from ingredient_alias where household_id is null and ingredient_id = :id").param("id", id).update();
			for (String alias : entry.aliases()) {
				jdbc.sql("""
						insert into ingredient_alias (id, ingredient_id, household_id, alias)
						select :aliasId, :id, null, :alias
						where not exists (select 1 from ingredient where household_id is null and lower(name) = lower(:alias))
						on conflict do nothing
						""").param("aliasId", UUID.randomUUID()).param("id", id).param("alias", alias).update();
			}

			List<UUID> keptSwaps = new ArrayList<>();
			for (Swap swap : entry.swaps()) {
				UUID swapId = jdbc.sql("""
						insert into substitution (id, household_id, ingredient_id, name, ratio_text, effect, allergen_note, origin, position)
						values (:newId, null, :id, :name, :how, :effect, :allergen, 'built_in', :position)
						on conflict (household_id, ingredient_id, lower(name)) do update set name = excluded.name,
						  ratio_text = excluded.ratio_text, effect = excluded.effect, allergen_note = excluded.allergen_note,
						  position = excluded.position
						returning id
						""").param("newId", UUID.randomUUID()).param("id", id).param("name", swap.name()).param("how", swap.how())
					.param("effect", swap.effect()).param("allergen", swap.allergen()).param("position", keptSwaps.size())
					.query(UUID.class).single();
				keptSwaps.add(swapId);
				jdbc.sql("delete from substitution_part where substitution_id = :swap").param("swap", swapId).update();
				for (int p = 0; p < swap.uses().size(); p++) {
					Use use = swap.uses().get(p);
					jdbc.sql("""
							insert into substitution_part (substitution_id, position, ingredient_id, factor)
							values (:swap, :position, :ingredient, :factor)
							""").param("swap", swapId).param("position", p).param("ingredient", builtIn(jdbc, use.name()))
						.param("factor", use.factor()).update();
				}
			}
			jdbc.sql("""
					delete from substitution where household_id is null and origin = 'built_in' and ingredient_id = :id
					and id not in (:kept)
					""").param("id", id).param("kept", keptSwaps).update();
		}

		// Entries taken out of the file lose their guide and built-in swaps, but the ingredient stays.
		List<UUID> all = List.copyOf(guided);
		jdbc.sql("delete from ingredient_guide where ingredient_id not in (:all)").param("all", all).update();
		jdbc.sql("delete from ingredient_guide_shop where ingredient_id not in (:all)").param("all", all).update();
		jdbc.sql("""
				delete from substitution where household_id is null and origin = 'built_in' and ingredient_id not in (:all)
				""").param("all", all).update();

		mergeHouseholdCopies(jdbc);
	}

	/** Households that typed "gochujang" before the guide had it now use the built-in one, with its guide. */
	static void mergeHouseholdCopies(JdbcClient jdbc) {
		record Copy(UUID household, UUID goes, UUID kept) {
		}
		List<Copy> copies = jdbc.sql("""
				select distinct on (h.id) h.household_id, h.id as goes, b.id as kept
				from ingredient h
				join (
				  select id, lower(name) as n from ingredient where household_id is null
				  union all
				  select ingredient_id, lower(alias) from ingredient_alias where household_id is null
				) b on b.n = lower(h.name)
				where h.household_id is not null
				order by h.id
				""").query((rs, n) -> new Copy(rs.getObject("household_id", UUID.class), rs.getObject("goes", UUID.class),
						rs.getObject("kept", UUID.class)))
			.list();
		for (Copy copy : copies) {
			IngredientMerge.merge(jdbc, copy.household(), copy.goes(), copy.kept());
		}
	}

	/** The built-in ingredient of that name (or its singular or plural), made if there isn't one. */
	private static UUID builtIn(JdbcClient jdbc, String name) {
		String exact = name.strip().toLowerCase(Locale.ROOT);
		return jdbc.sql("""
				select id from ingredient where household_id is null and lower(name) in (:names)
				order by lower(name) = :exact desc limit 1
				""").param("names", List.copyOf(IngredientCatalogue.variants(exact))).param("exact", exact)
			.query(UUID.class).optional().orElseGet(() -> {
				UUID id = UUID.randomUUID();
				jdbc.sql("insert into ingredient (id, household_id, name) values (:id, null, :name)")
					.param("id", id).param("name", name.strip()).update();
				return id;
			});
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.get(field);
		return value == null || value.isNull() ? null : value.asString();
	}

	private static List<String> strings(JsonNode node) {
		List<String> out = new ArrayList<>();
		if (node != null) {
			node.forEach(n -> out.add(n.asString()));
		}
		return out;
	}

	private static byte[] bytes() {
		try (InputStream in = new ClassPathResource(FILE).getInputStream()) {
			return in.readAllBytes();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
