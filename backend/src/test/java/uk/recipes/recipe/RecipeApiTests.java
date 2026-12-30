package uk.recipes.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ApiClient;
import uk.recipes.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class RecipeApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	ApiClient cook;

	@BeforeEach
	void signUp() {
		cook = ApiClient.newAccount(port);
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private static Map<String, Object> recipe(String title, List<String> ingredients) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("title", title);
		body.put("ingredients", ingredients);
		return body;
	}

	private JsonNode create(ApiClient client, Map<String, Object> body) {
		ApiClient.Response response = client.post("/api/recipes", json(body));
		assertThat(response.status()).as(response.body()).isEqualTo(201);
		return response.json();
	}

	private List<String> titles(ApiClient client, String query) {
		ApiClient.Response response = client.get("/api/recipes" + query);
		assertThat(response.status()).as(response.body()).isEqualTo(200);
		List<String> titles = new ArrayList<>();
		response.json().forEach(r -> titles.add(r.get("title").asString()));
		return titles;
	}

	private static String q(String words) {
		return "?q=" + URLEncoder.encode(words, StandardCharsets.UTF_8);
	}

	@Test
	void createsARecipeFromPastedLinesAndKeepsALineItCannotRead() {
		Map<String, Object> body = recipe("  Gochujang chicken traybake ", List.of(
				"8 chicken thighs", "", "For the sauce:", "3 tbsp gochujang", "200g", "1 lime (optional)"));
		body.put("steps", List.of("1. Heat the oven to 200°C.", "", "2) Roast for 35 minutes."));
		body.put("tags", List.of("Weeknight", " weeknight ", "Freezer", ""));
		body.put("servings", 4);
		body.put("prepMinutes", 10);
		body.put("cookMinutes", 40);
		body.put("sourceUrl", "https://example.com/traybake");

		JsonNode created = create(cook, body);
		assertThat(created.get("title").asString()).isEqualTo("Gochujang chicken traybake");
		assertThat(created.get("version").asLong()).isZero();
		assertThat(created.get("servings").asInt()).isEqualTo(4);
		assertThat(created.get("sourceUrl").asString()).isEqualTo("https://example.com/traybake");
		assertThat(created.get("timesMade").asInt()).isZero();

		JsonNode lines = created.get("ingredients");
		assertThat(lines).hasSize(4);
		assertThat(lines.get(0).get("text").asString()).isEqualTo("8 chicken thighs");
		assertThat(lines.get(0).get("quantity").asDouble()).isEqualTo(8);
		assertThat(lines.get(0).get("name").asString()).isEqualTo("chicken thighs");
		assertThat(lines.get(0).get("section").isNull()).isTrue();
		assertThat(lines.get(1).get("section").asString()).isEqualTo("For the sauce");
		assertThat(lines.get(1).get("unit").asString()).isEqualTo("tbsp");
		assertThat(lines.get(2).get("text").asString()).isEqualTo("200g");
		assertThat(lines.get(2).get("needsCheck").asBoolean()).isTrue();
		assertThat(lines.get(2).get("section").asString()).isEqualTo("For the sauce");
		assertThat(lines.get(3).get("optional").asBoolean()).isTrue();

		assertThat(created.get("steps").valueStream().map(JsonNode::asString))
			.containsExactly("Heat the oven to 200°C.", "Roast for 35 minutes.");
		assertThat(created.get("tags").valueStream().map(JsonNode::asString)).containsExactly("Freezer", "Weeknight");

		ApiClient.Response fetched = cook.get("/api/recipes/" + created.get("id").asString());
		assertThat(fetched.status()).isEqualTo(200);
		assertThat(fetched.json()).isEqualTo(created);
	}

	@Test
	void needsOnlyATitle() {
		JsonNode created = create(cook, Map.of("title", "Toast"));
		assertThat(created.get("ingredients")).isEmpty();
		assertThat(created.get("steps")).isEmpty();
		assertThat(created.get("servings").isNull()).isTrue();

		ApiClient.Response missing = cook.post("/api/recipes", json(Map.of("title", " ")));
		assertThat(missing.status()).isEqualTo(400);
		assertThat(missing.contentType()).startsWith("application/problem+json");
		assertThat(missing.json().at("/errors/title").asString()).isEqualTo("Add a name.");
	}

	@Test
	void refusesALinkThatIsNotAWebAddress() {
		for (String url : List.of("javascript:alert(1)", "ftp://example.com/x", "example.com")) {
			Map<String, Object> body = recipe("Soup", List.of());
			body.put("sourceUrl", url);
			ApiClient.Response response = cook.post("/api/recipes", json(body));
			assertThat(response.status()).as(url).isEqualTo(400);
			assertThat(response.json().at("/errors/sourceUrl").asString()).as(url).contains("https://");
		}
	}

	@Test
	void editingNeedsTheCurrentVersion() {
		JsonNode created = create(cook, recipe("Soup", List.of("1 leek")));
		String path = "/api/recipes/" + created.get("id").asString();

		Map<String, Object> edit = recipe("Leek and potato soup", List.of("3 leeks", "500g potatoes"));
		edit.put("version", 0);
		ApiClient.Response saved = cook.put(path, json(edit));
		assertThat(saved.status()).as(saved.body()).isEqualTo(200);
		assertThat(saved.json().get("title").asString()).isEqualTo("Leek and potato soup");
		assertThat(saved.json().get("ingredients")).hasSize(2);
		assertThat(saved.json().get("version").asLong()).isEqualTo(1);

		ApiClient.Response stale = cook.put(path, json(edit));
		assertThat(stale.status()).isEqualTo(409);
		assertThat(stale.contentType()).startsWith("application/problem+json");
		assertThat(stale.json().get("detail").asString()).contains("changed somewhere else");

		Map<String, Object> noVersion = recipe("Soup", List.of());
		assertThat(cook.put(path, json(noVersion)).json().at("/errors/version").isMissingNode()).isFalse();

		Map<String, Object> onlyLinesChange = recipe("Leek and potato soup", List.of("3 leeks"));
		onlyLinesChange.put("version", 1);
		assertThat(cook.put(path, json(onlyLinesChange)).json().get("version").asLong()).isEqualTo(2);
	}

	@Test
	void searchesTitlesIngredientsAndTags() {
		create(cook, recipe("Mapo tofu", List.of("400g firm tofu", "150g pork mince")));
		Map<String, Object> curry = recipe("Chickpea and spinach curry", List.of("2 tins chickpeas", "200g spinach"));
		curry.put("tags", List.of("Weeknight"));
		create(cook, curry);
		create(cook, recipe("100% rye bread", List.of("500g rye flour")));

		assertThat(titles(cook, "")).containsExactly("100% rye bread", "Chickpea and spinach curry", "Mapo tofu");
		assertThat(titles(cook, q("TOFU"))).containsExactly("Mapo tofu");
		assertThat(titles(cook, q("pork"))).containsExactly("Mapo tofu");
		assertThat(titles(cook, q("weeknight"))).containsExactly("Chickpea and spinach curry");
		assertThat(titles(cook, q("  curry   spinach "))).containsExactly("Chickpea and spinach curry");
		assertThat(titles(cook, q("tofu curry"))).isEmpty();
		assertThat(titles(cook, q("100%"))).containsExactly("100% rye bread");
		assertThat(titles(cook, q("%"))).containsExactly("100% rye bread");
		assertThat(titles(cook, q("_"))).isEmpty();
	}

	@Test
	void filtersByMadeAndFewToBuy() {
		create(cook, recipe("Five things", List.of("1 a", "1 b", "1 c", "1 d", "1 e")));
		create(cook, recipe("Four things and an extra", List.of("1 a", "1 b", "1 c", "1 d", "1 e (optional)")));
		create(cook, recipe("Four with one unreadable", List.of("1 a", "1 b", "1 c", "200g")));

		assertThat(titles(cook, "?show=few-to-buy")).containsExactly("Four with one unreadable", "Four things and an extra");
		assertThat(titles(cook, "?show=not-made")).hasSize(3);
		assertThat(titles(cook, "?show=made")).isEmpty();
		assertThat(cook.get("/api/recipes?show=everything").status()).isEqualTo(400);

		JsonNode first = cook.get("/api/recipes").json().get(2);
		assertThat(first.get("title").asString()).isEqualTo("Five things");
		assertThat(first.get("toBuy").asInt()).isEqualTo(5);
	}

	@Test
	void deletingArchivesAndUndoBringsItBack() {
		JsonNode created = create(cook, recipe("Shepherd’s pie", List.of("500g lamb mince")));
		String id = created.get("id").asString();

		assertThat(cook.delete("/api/recipes/" + id).status()).isEqualTo(204);
		assertThat(cook.get("/api/recipes/" + id).status()).isEqualTo(404);
		assertThat(titles(cook, "")).isEmpty();
		assertThat(jdbc.queryForObject("select archived_at is not null from recipe where id = ?::uuid", Boolean.class, id))
			.isTrue();

		ApiClient.Response restored = cook.post("/api/recipes/" + id + "/restore", null);
		assertThat(restored.status()).isEqualTo(200);
		assertThat(restored.json().get("ingredients")).hasSize(1);
		assertThat(titles(cook, "")).containsExactly("Shepherd’s pie");
	}

	@Test
	void aSecondUserGets404ForTheFirstUsersRecipes() {
		JsonNode created = create(cook, recipe("Mapo tofu", List.of("400g firm tofu")));
		String path = "/api/recipes/" + created.get("id").asString();

		ApiClient other = ApiClient.newAccount(port);
		Map<String, Object> edit = recipe("Mine now", List.of());
		edit.put("version", 0);
		for (ApiClient.Response response : List.of(other.get(path), other.put(path, json(edit)), other.delete(path),
				other.post(path + "/restore", null))) {
			assertThat(response.status()).isEqualTo(404);
			assertThat(response.contentType()).startsWith("application/problem+json");
		}
		assertThat(titles(other, "")).isEmpty();
		assertThat(titles(other, q("tofu"))).isEmpty();
		assertThat(cook.get(path).json().get("title").asString()).isEqualTo("Mapo tofu");
	}

	@Test
	void linksTheSameIngredientAcrossRecipes() {
		JsonNode a = create(cook, recipe("A", List.of("2 Onions, chopped")));
		JsonNode b = create(cook, recipe("B", List.of("1 onion")));
		UUID first = ingredientOf(a);
		UUID second = ingredientOf(b);
		assertThat(first).isNotNull().isEqualTo(second);
		assertThat(jdbc.queryForObject("select name from ingredient where id = ?", String.class, first)).isEqualTo("Onions");

		ApiClient other = ApiClient.newAccount(port);
		assertThat(ingredientOf(create(other, recipe("C", List.of("1 onion"))))).isNotEqualTo(first);
	}

	private UUID ingredientOf(JsonNode recipe) {
		return jdbc.queryForObject("select ingredient_id from recipe_ingredient where id = ?::uuid", UUID.class,
				recipe.at("/ingredients/0/id").asString());
	}

	@Test
	void needsSignIn() {
		ApiClient stranger = new ApiClient(port);
		assertThat(stranger.get("/api/recipes").status()).isEqualTo(401);
	}

	@Test
	void parsesLinesWithoutSaving() {
		ApiClient.Response response = cook.post("/api/ingredients/parse",
				json(Map.of("lines", List.of("½ tsp dried oregano", "", "Topping:", "200g"))));
		assertThat(response.status()).isEqualTo(200);
		JsonNode lines = response.json().get("lines");
		assertThat(lines).hasSize(3);
		assertThat(lines.get(0).get("quantity").asDouble()).isEqualTo(0.5);
		assertThat(lines.get(1).get("section").asString()).isEqualTo("Topping");
		assertThat(lines.get(2).get("needsCheck").asBoolean()).isTrue();
		assertThat(jdbc.queryForObject("select count(*) from ingredient where household_id is not null and name = 'dried oregano'", Integer.class))
			.isZero();
	}
}
