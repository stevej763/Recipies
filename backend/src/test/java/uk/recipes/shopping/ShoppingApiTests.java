package uk.recipes.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ApiClient;
import uk.recipes.TestcontainersConfiguration;

/** Milestone 6: the shopping list, the cupboard and the household's shops. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ShoppingApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort
	int port;

	ApiClient cook;

	@BeforeEach
	void signUp() {
		cook = ApiClient.newAccount(port);
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private String recipe(String title, int servings, String... lines) {
		ApiClient.Response created = cook.post("/api/recipes",
				json(Map.of("title", title, "servings", servings, "ingredients", List.of(lines))));
		assertThat(created.status()).as(created.body()).isEqualTo(201);
		return created.json().get("id").asString();
	}

	private JsonNode add(String recipeId, Map<String, Object> extra) {
		Map<String, Object> body = new LinkedHashMap<>(extra);
		body.put("recipeId", recipeId);
		ApiClient.Response response = cook.post("/api/list/recipes", json(body));
		assertThat(response.status()).as(response.body()).isEqualTo(201);
		return response.json();
	}

	private JsonNode add(String recipeId) {
		return add(recipeId, Map.of());
	}

	private JsonNode list() {
		ApiClient.Response response = cook.get("/api/list");
		assertThat(response.status()).as(response.body()).isEqualTo(200);
		return response.json();
	}

	private void toCupboard(String name) {
		ApiClient.Response response = cook.post("/api/cupboard", json(Map.of("name", name)));
		assertThat(response.status()).as(response.body()).isEqualTo(201);
	}

	private static JsonNode item(JsonNode list, String name) {
		for (JsonNode item : list.get("items")) {
			if (item.get("name").asString().equalsIgnoreCase(name)) {
				return item;
			}
		}
		throw new AssertionError("No " + name + " on " + list);
	}

	/** An item's amounts as text, such as ["1", "100 g"]. */
	private static List<String> amounts(JsonNode item) {
		List<String> out = new ArrayList<>();
		for (JsonNode a : item.get("amounts")) {
			String q = new java.math.BigDecimal(a.get("quantity").toString()).stripTrailingZeros().toPlainString();
			JsonNode unit = a.get("unit");
			out.add(unit == null || unit.isNull() ? q : q + " " + unit.asString());
		}
		return out;
	}

	private static List<String> names(JsonNode list) {
		List<String> out = new ArrayList<>();
		list.get("items").forEach(i -> out.add(i.get("name").asString()));
		return out;
	}

	private ApiClient.Response patch(JsonNode item, Map<String, Object> change) {
		Map<String, Object> body = new LinkedHashMap<>(change);
		body.put("version", item.get("version").asLong());
		return cook.patch("/api/list/items/" + item.get("id").asString(), json(body));
	}

	// --- adding a recipe

	@Test
	void oneTapAddsEverythingNotInTheCupboardAndNamesWhatItSkipped() {
		String curry = recipe("Chickpea curry", 4, "2 tins chickpeas", "200g spinach", "1 tin coconut milk",
				"2 tbsp medium curry powder", "salt (optional)");
		toCupboard("medium curry powder");

		JsonNode result = add(curry);

		assertThat(names(result.get("list"))).containsExactly("chickpeas", "spinach", "coconut milk");
		assertThat(result.get("added").asInt()).isEqualTo(3);
		assertThat(result.get("skipped").get(0).asString()).isEqualTo("medium curry powder");
		assertThat(result.get("skipped")).hasSize(1);
		JsonNode spinach = item(result.get("list"), "spinach");
		assertThat(amounts(spinach)).containsExactly("200 g");
		assertThat(spinach.get("forRecipes").get(0).asString()).isEqualTo("Chickpea curry");
		assertThat(spinach.get("checked").asBoolean()).isFalse();
		assertThat(result.get("list").get("batches").get(0).get("title").asString()).isEqualTo("Chickpea curry");
	}

	@Test
	void theFourMergeExamplesFromThePlan() {
		String a = recipe("Bread", 1, "200g flour", "100ml milk", "1 onion", "salt");
		String b = recipe("Pie", 1, "0.5kg flour", "2 tbsp milk", "100g onion", "5g salt");
		add(a);
		JsonNode list = add(b).get("list");

		assertThat(amounts(item(list, "flour"))).containsExactly("700 g");
		assertThat(amounts(item(list, "milk"))).containsExactly("130 ml");
		assertThat(amounts(item(list, "onion"))).containsExactly("1", "100 g");
		assertThat(amounts(item(list, "salt"))).containsExactly("5 g");
		assertThat(item(list, "flour").get("forRecipes")).hasSize(2);
		assertThat(list.get("items")).hasSize(4);
	}

	@Test
	void amountsAreScaledToThePortionsChosen() {
		String mapo = recipe("Mapo tofu", 2, "400g firm tofu", "3 cloves garlic", "2-3 spring onions");
		JsonNode list = add(mapo, Map.of("servings", 4)).get("list");
		assertThat(amounts(item(list, "firm tofu"))).containsExactly("800 g");
		assertThat(amounts(item(list, "garlic"))).containsExactly("6 clove");
		assertThat(amounts(item(list, "spring onions"))).as("the top of a range").containsExactly("6");
		assertThat(list.get("batches").get(0).get("servings").asInt()).isEqualTo(4);
	}

	@Test
	void aLineThatCouldNotBeReadGoesOnAsTyped() {
		String r = recipe("Odd one", 2, "a good glug of something nice");
		JsonNode list = add(r).get("list");
		assertThat(list.get("items")).hasSize(1);
		JsonNode odd = list.get("items").get(0);
		assertThat(odd.get("amounts")).isEmpty();
		assertThat(odd.get("forRecipes").get(0).asString()).isEqualTo("Odd one");
	}

	@Test
	void addingTheSameRecipeAgainAsksAboutASecondBatch() {
		String curry = recipe("Chickpea curry", 4, "200g spinach");
		add(curry);

		ApiClient.Response again = cook.post("/api/list/recipes", json(Map.of("recipeId", curry)));
		assertThat(again.status()).isEqualTo(409);
		assertThat(again.json().get("alreadyOnList").asBoolean()).isTrue();
		assertThat(amounts(item(list(), "spinach"))).containsExactly("200 g");

		JsonNode list = add(curry, Map.of("anotherBatch", true)).get("list");
		assertThat(amounts(item(list, "spinach"))).containsExactly("400 g");
		assertThat(list.get("batches")).hasSize(2);
	}

	@Test
	void removingOneRecipeLeavesTheOtherRecipesAmounts() {
		String curry = recipe("Chickpea curry", 4, "3 cloves garlic", "200g spinach");
		String mapo = recipe("Mapo tofu", 2, "3 cloves garlic", "400g firm tofu");
		add(curry);
		JsonNode both = add(mapo).get("list");
		assertThat(amounts(item(both, "garlic"))).containsExactly("6 clove");

		String curryBatch = both.get("batches").get(0).get("id").asString();
		ApiClient.Response removed = cook.delete("/api/list/batches/" + curryBatch);
		assertThat(removed.status()).as(removed.body()).isEqualTo(200);

		JsonNode left = removed.json();
		assertThat(names(left)).containsExactlyInAnyOrder("garlic", "firm tofu");
		assertThat(amounts(item(left, "garlic"))).containsExactly("3 clove");
		assertThat(item(left, "garlic").get("forRecipes")).hasSize(1);
		assertThat(left.get("batches")).hasSize(1);
		assertThat(left.get("batches").get(0).get("title").asString()).isEqualTo("Mapo tofu");
	}

	@Test
	void removingARecipeKeepsWhatWasTypedByHand() {
		String curry = recipe("Chickpea curry", 4, "200g spinach");
		JsonNode added = add(curry);
		cook.post("/api/list/items", json(Map.of("text", "100g spinach")));
		JsonNode left = cook.delete("/api/list/batches/" + added.get("batchId").asString()).json();
		assertThat(amounts(item(left, "spinach"))).containsExactly("100 g");
		assertThat(item(left, "spinach").get("forRecipes")).isEmpty();
	}

	@Test
	void whatToBuyShowsEveryLineAndChangesTheBatch() {
		String curry = recipe("Chickpea curry", 4, "2 tins chickpeas", "200g spinach", "2 tbsp medium curry powder");
		toCupboard("medium curry powder");

		JsonNode before = cook.post("/api/list/preview", json(Map.of("recipeId", curry))).json();
		assertThat(before.get("onList").asBoolean()).isFalse();
		assertThat(before.get("lines")).hasSize(3);
		JsonNode curryLine = before.get("lines").get(2);
		assertThat(curryLine.get("inCupboard").asBoolean()).isTrue();
		assertThat(curryLine.get("chosen").asBoolean()).isFalse();

		JsonNode added = add(curry);
		String batchId = added.get("batchId").asString();
		JsonNode preview = cook.post("/api/list/preview", json(Map.of("recipeId", curry, "batchId", batchId))).json();
		assertThat(preview.get("onList").asBoolean()).isTrue();
		assertThat(preview.get("lines").get(0).get("chosen").asBoolean()).isTrue();

		String chickpeas = preview.get("lines").get(0).get("lineId").asString();
		String curryPowder = preview.get("lines").get(2).get("lineId").asString();
		ApiClient.Response changed = cook.put("/api/list/batches/" + batchId,
				json(Map.of("lineIds", List.of(chickpeas, curryPowder))));
		assertThat(changed.status()).as(changed.body()).isEqualTo(200);
		assertThat(names(changed.json())).containsExactlyInAnyOrder("chickpeas", "medium curry powder");
	}

	@Test
	void choosingLinesFromAnotherRecipeIsRefused() {
		String curry = recipe("Chickpea curry", 4, "200g spinach");
		String other = recipe("Other", 4, "1 lemon");
		String lemonLine = cook.get("/api/recipes/" + other).json().get("ingredients").get(0).get("id").asString();
		ApiClient.Response response = cook.post("/api/list/recipes", json(Map.of("recipeId", curry, "lineIds", List.of(lemonLine))));
		assertThat(response.status()).isEqualTo(400);
		assertThat(response.json().get("errors").get("lineIds").asString()).isEqualTo("Choose lines from this recipe.");
	}

	// --- items by hand, ticking and moving

	@Test
	void itemsTypedByHandJoinTheirIngredientsRow() {
		String curry = recipe("Chickpea curry", 4, "1 pomelo");
		add(curry);
		JsonNode list = cook.post("/api/list/items", json(Map.of("text", "2 pomelos"))).json();
		assertThat(list.get("items")).hasSize(1);
		assertThat(amounts(item(list, "pomelo"))).containsExactly("3");

		JsonNode more = cook.post("/api/list/items", json(Map.of("text", "Kitchen roll"))).json();
		assertThat(names(more)).containsExactly("pomelo", "Kitchen roll");
		assertThat(item(more, "kitchen roll").get("amounts")).isEmpty();
		assertThat(item(more, "kitchen roll").get("forRecipes")).isEmpty();

		ApiClient.Response blank = cook.post("/api/list/items", json(Map.of("text", "  ")));
		assertThat(blank.status()).isEqualTo(400);
	}

	@Test
	void tickingUsesTheVersionAndAStaleOneIsRefused() {
		JsonNode list = cook.post("/api/list/items", json(Map.of("text", "milk"))).json();
		JsonNode milk = item(list, "milk");

		JsonNode ticked = patch(milk, Map.of("checked", true)).json();
		assertThat(item(ticked, "milk").get("checked").asBoolean()).isTrue();

		ApiClient.Response stale = patch(milk, Map.of("checked", false));
		assertThat(stale.status()).isEqualTo(409);

		JsonNode unticked = patch(item(ticked, "milk"), Map.of("checked", false)).json();
		assertThat(item(unticked, "milk").get("checked").asBoolean()).isFalse();
	}

	@Test
	void addingMoreToATickedRowUnticksIt() {
		JsonNode list = cook.post("/api/list/items", json(Map.of("text", "milk"))).json();
		patch(item(list, "milk"), Map.of("checked", true));
		JsonNode after = cook.post("/api/list/items", json(Map.of("text", "1 l milk"))).json();
		assertThat(item(after, "milk").get("checked").asBoolean()).isFalse();
	}

	@Test
	void anItemMovesToAShop() {
		JsonNode list = cook.post("/api/list/items", json(Map.of("text", "milk"))).json();
		JsonNode shops = cook.get("/api/shops").json();
		String lidl = null;
		for (JsonNode s : shops) {
			if (s.get("name").asString().equals("Lidl")) {
				lidl = s.get("id").asString();
			}
		}
		JsonNode moved = patch(item(list, "milk"), Map.of("shopId", lidl)).json();
		assertThat(item(moved, "milk").get("shopName").asString()).isEqualTo("Lidl");

		ApiClient.Response nowhere = patch(item(moved, "milk"), Map.of("shopId", java.util.UUID.randomUUID().toString()));
		assertThat(nowhere.status()).isEqualTo(400);
	}

	@Test
	void removingAnItem() {
		JsonNode list = cook.post("/api/list/items", json(Map.of("text", "milk"))).json();
		ApiClient.Response removed = cook.delete("/api/list/items/" + item(list, "milk").get("id").asString());
		assertThat(removed.status()).isEqualTo(200);
		assertThat(removed.json().get("items")).isEmpty();
	}

	// --- finish shop

	@Test
	void finishShopClearsTickedItemsAndPutsThoseThatKeepInTheCupboard() {
		String curry = recipe("Chickpea curry", 4, "2 tins chickpeas", "200g spinach", "1 tin coconut milk");
		JsonNode list = add(curry).get("list");
		assertThat(item(list, "chickpeas").get("keeps").asBoolean()).isTrue();
		assertThat(item(list, "spinach").get("keeps").asBoolean()).isFalse();
		list = patch(item(list, "chickpeas"), Map.of("checked", true)).json();
		list = patch(item(list, "spinach"), Map.of("checked", true)).json();

		ApiClient.Response finished = cook.post("/api/list/finish", null);
		assertThat(finished.status()).as(finished.body()).isEqualTo(200);
		JsonNode result = finished.json();
		assertThat(result.get("cleared").asInt()).isEqualTo(2);
		assertThat(result.get("toCupboard")).hasSize(1);
		assertThat(result.get("toCupboard").get(0).asString()).isEqualTo("chickpeas");
		assertThat(names(result.get("list"))).containsExactly("coconut milk");

		JsonNode cupboard = cook.get("/api/cupboard").json();
		assertThat(cupboard).hasSize(1);
		assertThat(cupboard.get(0).get("name").asString()).isEqualTo("chickpeas");

		JsonNode recipe = cook.get("/api/recipes/" + curry).json();
		assertThat(recipe.get("ingredients").get(0).get("inCupboard").asBoolean()).isTrue();
		assertThat(recipe.get("toBuy").asInt()).isEqualTo(2);
		assertThat(recipe.get("onList").asBoolean()).as("coconut milk is still on the list").isTrue();
	}

	@Test
	void anItemCanBeToldToKeep() {
		JsonNode list = cook.post("/api/list/items", json(Map.of("text", "sourdough loaf"))).json();
		JsonNode loaf = item(list, "sourdough loaf");
		assertThat(loaf.get("keeps").asBoolean()).isFalse();
		list = patch(loaf, Map.of("keeps", true, "checked", true)).json();
		assertThat(item(list, "sourdough loaf").get("keeps").asBoolean()).isTrue();

		JsonNode result = cook.post("/api/list/finish", null).json();
		assertThat(result.get("toCupboard").get(0).asString()).isEqualTo("sourdough loaf");
		assertThat(result.get("list").get("items")).isEmpty();
	}

	@Test
	void finishingTheLastOfARecipeTakesItOffTheList() {
		String curry = recipe("Chickpea curry", 4, "200g spinach");
		JsonNode list = add(curry).get("list");
		patch(item(list, "spinach"), Map.of("checked", true));
		JsonNode result = cook.post("/api/list/finish", null).json();
		assertThat(result.get("list").get("batches")).isEmpty();
		assertThat(cook.get("/api/recipes/" + curry).json().get("onList").asBoolean()).isFalse();
	}

	// --- cupboard

	@Test
	void theCupboardAddsMarksAndRunsOut() {
		toCupboard("Olive oil");
		toCupboard("olive oil");
		toCupboard("basmati rice");
		JsonNode cupboard = cook.get("/api/cupboard").json();
		assertThat(cupboard).hasSize(2);
		assertThat(cupboard.get(0).get("name").asString()).isEqualTo("basmati rice");
		String oil = cupboard.get(1).get("ingredientId").asString();

		JsonNode marked = cook.put("/api/cupboard/" + oil, json(Map.of("alwaysHave", true))).json();
		assertThat(marked.get(1).get("alwaysHave").asBoolean()).isTrue();

		ApiClient.Response ranOut = cook.delete("/api/cupboard/" + oil + "?addToList=true");
		assertThat(ranOut.status()).as(ranOut.body()).isEqualTo(200);
		assertThat(ranOut.json()).hasSize(1);
		assertThat(names(list())).containsExactly("olive oil");

		assertThat(cook.delete("/api/cupboard/" + oil).status()).isEqualTo(404);
	}

	@Test
	void fewToBuyCountsTheCupboard() {
		recipe("Five things", 2, "1 lemon", "2 limes", "1 onion", "3 carrots", "1 leek");
		String few = cook.get("/api/recipes?show=few-to-buy").body();
		assertThat(few).doesNotContain("Five things");

		toCupboard("onion");
		JsonNode now = cook.get("/api/recipes?show=few-to-buy").json();
		assertThat(now).hasSize(1);
		assertThat(now.get(0).get("toBuy").asInt()).isEqualTo(4);
		assertThat(now.get(0).get("onList").asBoolean()).isFalse();
	}

	// --- shops

	@Test
	void aNewHouseholdStartsWithSevenShops() {
		List<String> shops = new ArrayList<>();
		cook.get("/api/shops").json().forEach(s -> shops.add(s.get("name").asString()));
		assertThat(shops).containsExactly("Aldi", "Tesco", "Sainsbury’s", "Asda", "Morrisons", "Lidl", "Waitrose");
	}

	@Test
	void shopsCanBeAddedMovedAndRemoved() {
		JsonNode withMs = cook.post("/api/shops", json(Map.of("name", "m and s"))).json();
		assertThat(withMs.get(7).get("name").asString()).as("the built-in chain").isEqualTo("M&S");

		JsonNode same = cook.post("/api/shops", json(Map.of("name", "sainsburys"))).json();
		assertThat(same).hasSize(8);

		JsonNode local = cook.post("/api/shops", json(Map.of("name", "Patel’s corner shop"))).json();
		assertThat(local).hasSize(9);
		String patel = local.get(8).get("id").asString();

		JsonNode moved = cook.patch("/api/shops/" + patel, json(Map.of("position", 0))).json();
		assertThat(moved.get(0).get("name").asString()).isEqualTo("Patel’s corner shop");

		String aldi = moved.get(1).get("id").asString();
		JsonNode removed = cook.delete("/api/shops/" + aldi).json();
		assertThat(removed).hasSize(8);
		assertThat(removed.toString()).doesNotContain("Aldi");

		JsonNode back = cook.post("/api/shops", json(Map.of("name", "Aldi"))).json();
		assertThat(back.get(8).get("name").asString()).as("added back at the end").isEqualTo("Aldi");

		assertThat(cook.post("/api/shops", json(Map.of("name", " "))).status()).isEqualTo(400);
	}

	// --- households

	@Test
	void anotherHouseholdCannotSeeOrChangeTheList() {
		String curry = recipe("Chickpea curry", 4, "200g spinach");
		JsonNode added = add(curry);
		JsonNode spinach = item(added.get("list"), "spinach");
		ApiClient other = ApiClient.newAccount(port);

		assertThat(other.get("/api/list").json().get("items")).isEmpty();
		assertThat(other.post("/api/list/recipes", json(Map.of("recipeId", curry))).status()).isEqualTo(404);
		assertThat(other.post("/api/list/preview", json(Map.of("recipeId", curry))).status()).isEqualTo(404);
		assertThat(other.patch("/api/list/items/" + spinach.get("id").asString(),
				json(Map.of("version", spinach.get("version").asLong(), "checked", true))).status()).isEqualTo(404);
		assertThat(other.delete("/api/list/items/" + spinach.get("id").asString()).status()).isEqualTo(404);
		assertThat(other.delete("/api/list/batches/" + added.get("batchId").asString()).status()).isEqualTo(404);

		other.post("/api/list/items", json(Map.of("text", "bread")));
		assertThat(other.delete("/api/list/items/" + spinach.get("id").asString()).status()).isEqualTo(404);
		assertThat(other.delete("/api/list/batches/" + added.get("batchId").asString()).status()).isEqualTo(404);
		assertThat(other.post("/api/list/items", json(Map.of("ingredientId", spinach.get("ingredientId").asString()))).status())
			.as("another household's own ingredient").isEqualTo(404);
		assertThat(names(list())).containsExactly("spinach");
	}

	@Test
	void signedOutIsRefused() {
		ApiClient stranger = new ApiClient(port);
		assertThat(stranger.get("/api/list").status()).isEqualTo(401);
		assertThat(stranger.get("/api/cupboard").status()).isEqualTo(401);
		assertThat(stranger.get("/api/shops").status()).isEqualTo(401);
	}
}
