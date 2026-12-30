package uk.recipes.ingredient;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ApiClient;
import uk.recipes.TestHome;
import uk.recipes.TestcontainersConfiguration;

/** Milestone 7: the built-in guide, labelled places and ranked swaps, with no AI key set. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class IngredientHelpApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort
	int port;

	@Autowired
	TestHome testHome;

	ApiClient cook;

	@BeforeEach
	void signUp() {
		cook = testHome.resetAndUnlock(port);
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private static JsonNode ok(ApiClient.Response response) {
		assertThat(response.status()).as(response.body()).isBetween(200, 299);
		return response.body().isEmpty() ? null : response.json();
	}

	private JsonNode recipe(String title, String... lines) {
		return ok(cook.post("/api/recipes", json(Map.of("title", title, "servings", 4, "ingredients", List.of(lines)))));
	}

	private JsonNode reload(JsonNode recipe) {
		return ok(cook.get("/api/recipes/" + recipe.get("id").asString()));
	}

	private void toCupboard(String... names) {
		for (String name : names) {
			ok(cook.post("/api/cupboard", json(Map.of("name", name))));
		}
	}

	private JsonNode help(String ingredientId, JsonNode recipe) {
		return ok(cook.get("/api/ingredients/" + ingredientId + "/help" + (recipe == null ? "" : "?recipeId=" + recipe.get("id").asString())));
	}

	private static List<String> texts(JsonNode array, String field) {
		List<String> out = new ArrayList<>();
		array.forEach(n -> out.add(n.get(field).asString()));
		return out;
	}

	private static JsonNode swap(JsonNode help, String name) {
		for (JsonNode s : help.get("swaps")) {
			if (s.get("name").asString().equals(name)) {
				return s;
			}
		}
		throw new AssertionError("No swap " + name + " in " + help);
	}

	private JsonNode list() {
		return ok(cook.get("/api/list"));
	}

	private static List<String> names(JsonNode list) {
		List<String> out = new ArrayList<>();
		list.get("items").forEach(i -> out.add(i.get("name").asString()));
		return out;
	}

	@Test
	void theGuideShowsLabelledPlacesAndRankedSwapsWithNoAiKey() {
		JsonNode traybake = recipe("Gochujang traybake", "8 chicken thighs", "3 tbsp gochujang");
		JsonNode line = traybake.get("ingredients").get(1);
		assertThat(line.get("inGuide").asBoolean()).isTrue();
		assertThat(traybake.get("ingredients").get(0).get("inGuide").asBoolean()).isFalse();
		toCupboard("chilli flakes", "soy sauce", "honey");

		JsonNode help = help(line.get("ingredientId").asString(), traybake);

		assertThat(help.get("name").asString()).isEqualTo("gochujang");
		assertThat(help.get("inGuide").asBoolean()).isTrue();
		assertThat(help.get("builtIn").asBoolean()).isTrue();
		assertThat(help.get("description").asString()).startsWith("A thick Korean paste");
		assertThat(help.get("reviewedOn").isNull()).as("a draft until a person checks it").isTrue();
		// Commonly stocked, among this household's shops, in its own order.
		assertThat(texts(help.get("stocked"), "shopName")).containsExactly("Tesco", "Sainsbury’s", "Asda", "Morrisons", "Waitrose");
		assertThat(help.get("stocked").get(0).get("where").asString()).isEqualTo("World foods");
		// Only the shops whose search links were checked.
		assertThat(texts(help.get("links"), "shopName")).containsExactly("Morrisons", "Lidl");
		assertThat(help.get("links").get(1).get("url").asString()).isEqualTo("https://www.lidl.co.uk/q/search?q=gochujang");
		assertThat(help.get("bought")).isEmpty();

		// Everything for the first swap is in the cupboard, so it ranks first and needs nothing.
		JsonNode swaps = help.get("swaps");
		assertThat(texts(swaps, "name")).containsExactly("Chilli flakes, soy sauce and honey", "Sriracha and white miso");
		assertThat(swaps.get(0).get("inCupboard").asBoolean()).isTrue();
		assertThat(swaps.get(0).get("needs")).isEmpty();
		assertThat(swaps.get(0).get("how").asString()).startsWith("For each tablespoon");
		assertThat(swaps.get(1).get("inCupboard").asBoolean()).isFalse();
		assertThat(swaps.get(1).get("needs").toString()).contains("sriracha", "white miso");
		assertThat(swaps.get(0).get("origin").asString()).isEqualTo("built_in");
	}

	@Test
	void aSwapThatWorkedRanksFirstAndOneThatDidntIsHidden() {
		JsonNode traybake = recipe("Gochujang traybake", "3 tbsp gochujang");
		String gochujang = traybake.get("ingredients").get(0).get("ingredientId").asString();
		toCupboard("chilli flakes", "soy sauce", "honey");
		JsonNode help = help(gochujang, null);
		String inCupboard = swap(help, "Chilli flakes, soy sauce and honey").get("id").asString();
		String other = swap(help, "Sriracha and white miso").get("id").asString();

		ok(cook.put("/api/substitutions/" + other + "/verdict", json(Map.of("worked", true))));
		help = help(gochujang, null);
		assertThat(texts(help.get("swaps"), "name")).containsExactly("Sriracha and white miso", "Chilli flakes, soy sauce and honey");
		assertThat(help.get("swaps").get(0).get("worked").asBoolean()).isTrue();

		ok(cook.put("/api/substitutions/" + inCupboard + "/verdict", json(Map.of("worked", false))));
		assertThat(texts(help(gochujang, null).get("swaps"), "name")).containsExactly("Sriracha and white miso");

		Map<String, Object> forget = new LinkedHashMap<>();
		forget.put("worked", null);
		ok(cook.put("/api/substitutions/" + inCupboard + "/verdict", json(forget)));
		assertThat(help(gochujang, null).get("swaps")).hasSize(2);
	}

	@Test
	void aSwapWithAnAllergenSaysSo() {
		JsonNode recipe = recipe("Miso glaze", "2 tbsp white miso");
		JsonNode help = help(recipe.get("ingredients").get(0).get("ingredientId").asString(), null);
		assertThat(swap(help, "Soy sauce").get("allergen").asString()).contains("wheat").contains("Check the label");
	}

	@Test
	void useThisInsteadChangesTheListAndThisCookThenEndsWhenTheCookIsLogged() {
		JsonNode traybake = recipe("Gochujang traybake", "8 chicken thighs", "3 tbsp gochujang");
		String gochujang = traybake.get("ingredients").get(1).get("ingredientId").asString();
		toCupboard("soy sauce", "honey");
		ok(cook.post("/api/list/recipes", json(Map.of("recipeId", traybake.get("id").asString()))));
		assertThat(names(list())).containsExactly("chicken thighs", "gochujang");

		String swapId = swap(help(gochujang, traybake), "Chilli flakes, soy sauce and honey").get("id").asString();
		ok(cook.put("/api/recipes/" + traybake.get("id").asString() + "/swaps/" + gochujang,
				json(Map.of("substitutionId", swapId))));

		// Soy sauce and honey are in the cupboard, so only the chilli flakes go on.
		assertThat(names(list())).containsExactly("chicken thighs", "chilli flakes");
		JsonNode line = reload(traybake).get("ingredients").get(1);
		assertThat(line.get("swap").get("name").asString()).isEqualTo("Chilli flakes, soy sauce and honey");
		assertThat(line.get("text").asString()).as("the recipe itself is unchanged").isEqualTo("3 tbsp gochujang");
		assertThat(help(gochujang, traybake).get("swaps").get(0).get("active").asBoolean()).isTrue();

		JsonNode cooked = ok(cook.post("/api/recipes/" + traybake.get("id").asString() + "/cooks", "{}"));
		assertThat(cooked.get("swaps").get(0).get("name").asString()).isEqualTo("Chilli flakes, soy sauce and honey");
		assertThat(cooked.get("swaps").get(0).get("insteadOf").asString()).isEqualTo("gochujang");
		assertThat(reload(traybake).get("ingredients").get(1).get("swap").isNull()).isTrue();
	}

	@Test
	void goingBackPutsTheOriginalBackOnTheList() {
		JsonNode traybake = recipe("Gochujang traybake", "3 tbsp gochujang");
		String id = traybake.get("id").asString();
		String gochujang = traybake.get("ingredients").get(0).get("ingredientId").asString();
		ok(cook.post("/api/list/recipes", json(Map.of("recipeId", id))));
		String swapId = swap(help(gochujang, traybake), "Chilli flakes, soy sauce and honey").get("id").asString();
		ok(cook.put("/api/recipes/" + id + "/swaps/" + gochujang, json(Map.of("substitutionId", swapId))));
		assertThat(names(list())).containsExactly("chilli flakes", "soy sauce", "honey");

		ok(cook.delete("/api/recipes/" + id + "/swaps/" + gochujang));
		assertThat(names(list())).containsExactly("gochujang");
	}

	@Test
	void anotherNameFindsTheBuiltInIngredient() {
		JsonNode recipe = recipe("Bhajis", "1 tsp kalonji", "200g besan");
		JsonNode lines = recipe.get("ingredients");
		assertThat(lines.get(0).get("inGuide").asBoolean()).isTrue();
		assertThat(help(lines.get(0).get("ingredientId").asString(), null).get("name").asString()).isEqualTo("nigella seeds");
		assertThat(help(lines.get(1).get("ingredientId").asString(), null).get("name").asString()).isEqualTo("gram flour");

		assertThat(texts(ok(cook.get("/api/ingredients?q=gochu")), "name")).startsWith("gochugaru", "gochujang");
		assertThat(texts(ok(cook.get("/api/ingredients?q=korean%20chilli%20paste")), "name")).containsExactly("gochujang");
	}

	@Test
	void sameAsAnotherIngredientMergesTheTwoAndMovesTheirHistory() {
		JsonNode salad = recipe("Salad", "4 scallions");
		JsonNode stirFry = recipe("Stir fry", "4 spring onions");
		String scallions = salad.get("ingredients").get(0).get("ingredientId").asString();
		String springOnions = stirFry.get("ingredients").get(0).get("ingredientId").asString();
		toCupboard("scallions");
		ok(cook.post("/api/list/recipes", json(Map.of("recipeId", stirFry.get("id").asString(), "lineIds",
				List.of(stirFry.get("ingredients").get(0).get("id").asString())))));
		ok(cook.post("/api/list/items", json(Map.of("text", "2 scallions"))));
		assertThat(names(list())).containsExactly("spring onions", "scallions");

		JsonNode kept = ok(cook.post("/api/ingredients/" + scallions + "/merge", json(Map.of("keepId", springOnions))));

		assertThat(kept.get("name").asString()).isEqualTo("spring onions");
		assertThat(reload(salad).get("ingredients").get(0).get("ingredientId").asString()).isEqualTo(springOnions);
		assertThat(reload(salad).get("ingredients").get(0).get("text").asString()).isEqualTo("4 scallions");
		assertThat(names(list())).containsExactly("spring onions");
		JsonNode cupboard = ok(cook.get("/api/cupboard"));
		assertThat(texts(cupboard, "name")).containsExactly("spring onions");
		// The name that went is now another name for the one kept.
		JsonNode typed = recipe("Soup", "2 scallions");
		assertThat(typed.get("ingredients").get(0).get("ingredientId").asString()).isEqualTo(springOnions);
		assertThat(cook.get("/api/ingredients/" + scallions + "/help").status()).isEqualTo(404);
	}

	@Test
	void aBuiltInIngredientCanOnlyBeKept() {
		JsonNode recipe = recipe("Traybake", "3 tbsp gochujang", "2 tbsp korean paste");
		String gochujang = recipe.get("ingredients").get(0).get("ingredientId").asString();
		String mine = recipe.get("ingredients").get(1).get("ingredientId").asString();

		ApiClient.Response refused = cook.post("/api/ingredients/" + gochujang + "/merge", json(Map.of("keepId", mine)));
		assertThat(refused.status()).isEqualTo(409);

		ok(cook.post("/api/ingredients/" + mine + "/merge", json(Map.of("keepId", gochujang))));
		assertThat(reload(recipe).get("ingredients").get(1).get("inGuide").asBoolean()).isTrue();
	}

	@Test
	void aLockedBrowserCanReadHelpButNotChangeAnything() {
		JsonNode salad = recipe("Salad", "4 scallions", "3 tbsp gochujang");
		String scallions = salad.get("ingredients").get(0).get("ingredientId").asString();
		String gochujang = salad.get("ingredients").get(1).get("ingredientId").asString();
		String swapId = help(gochujang, null).get("swaps").get(0).get("id").asString();
		ApiClient visitor = new ApiClient(port);

		assertThat(visitor.get("/api/ingredients/" + scallions + "/help").status()).isEqualTo(200);
		assertThat(visitor.get("/api/ingredients?q=scall").json()).isNotEmpty();
		assertThat(visitor.post("/api/ingredients/" + scallions + "/merge", json(Map.of("keepId", gochujang))).status())
			.isEqualTo(401);
		assertThat(visitor.put("/api/recipes/" + salad.get("id").asString() + "/swaps/" + gochujang,
				json(Map.of("substitutionId", swapId))).status()).isEqualTo(401);
		assertThat(visitor.delete("/api/recipes/" + salad.get("id").asString() + "/swaps/" + gochujang).status())
			.isEqualTo(401);
		assertThat(visitor.put("/api/substitutions/" + swapId + "/verdict", json(Map.of("worked", true))).status())
			.isEqualTo(401);
	}

}
