package uk.recipes.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ApiClient;
import uk.recipes.TestHome;
import uk.recipes.TestcontainersConfiguration;

/** Milestone 7: purchases teach the app where things are bought, and a pin overrides that. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ShopLearningApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort
	int port;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TestHome testHome;

	ApiClient cook;
	Map<String, String> shops = new LinkedHashMap<>();

	@BeforeEach
	void signUp() {
		cook = testHome.resetAndUnlock(port);
		for (JsonNode shop : ok(cook.get("/api/shops"))) {
			shops.put(shop.get("name").asString(), shop.get("id").asString());
		}
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private static JsonNode ok(ApiClient.Response response) {
		assertThat(response.status()).as(response.body()).isBetween(200, 299);
		return response.body().isEmpty() ? null : response.json();
	}

	private JsonNode recipe(String title, String... lines) {
		return ok(cook.post("/api/recipes", json(Map.of("title", title, "servings", 2, "ingredients", List.of(lines)))));
	}

	private String ingredientOf(JsonNode recipe, int line) {
		return recipe.get("ingredients").get(line).get("ingredientId").asString();
	}

	private UUID household(JsonNode recipe) {
		return jdbc.sql("select household_id from recipe where id = :id").param("id", UUID.fromString(recipe.get("id").asString()))
			.query(UUID.class).single();
	}

	private void boughtBefore(JsonNode recipe, String ingredientId, String shop, int daysAgo) {
		jdbc.sql("""
				insert into purchase (id, household_id, ingredient_id, shop_id, purchased_at)
				values (:id, :household, :ingredient, :shop, :at)
				""").param("id", UUID.randomUUID()).param("household", household(recipe))
			.param("ingredient", UUID.fromString(ingredientId)).param("shop", UUID.fromString(shops.get(shop)))
			.param("at", Timestamp.from(Instant.now().minus(Duration.ofDays(daysAgo)))).update();
	}

	private JsonNode list() {
		return ok(cook.get("/api/list"));
	}

	private static JsonNode item(JsonNode list, String name) {
		for (JsonNode item : list.get("items")) {
			if (item.get("name").asString().equalsIgnoreCase(name)) {
				return item;
			}
		}
		throw new AssertionError("No " + name + " on " + list);
	}

	private JsonNode patch(JsonNode item, Map<String, Object> change) {
		Map<String, Object> body = new LinkedHashMap<>(change);
		body.put("version", item.get("version").asLong());
		return ok(cook.patch("/api/list/items/" + item.get("id").asString(), json(body)));
	}

	private JsonNode help(String ingredientId) {
		return ok(cook.get("/api/ingredients/" + ingredientId + "/help"));
	}

	private int purchases(String ingredientId) {
		return jdbc.sql("select count(*) from purchase where ingredient_id = :id").param("id", UUID.fromString(ingredientId))
			.query(Integer.class).single();
	}

	private JsonNode addToList(JsonNode recipe) {
		return ok(cook.post("/api/list/recipes", json(Map.of("recipeId", recipe.get("id").asString()))));
	}

	@Test
	void onePurchaseTodayAtLidlBeatsTwoAtTescoHalfAYearAgo() {
		JsonNode traybake = recipe("Traybake", "8 chicken thighs");
		String thighs = ingredientOf(traybake, 0);
		boughtBefore(traybake, thighs, "Tesco", 180);
		boughtBefore(traybake, thighs, "Tesco", 180);
		assertThat(help(thighs).get("suggestion").get("shopName").asString()).isEqualTo("Tesco");

		// Shopping at Lidl, with the item still under Tesco: the tick records Lidl.
		JsonNode onList = item(addToList(traybake).get("list"), "chicken thighs");
		assertThat(onList.get("shopName").asString()).isEqualTo("Tesco");
		patch(onList, Map.of("checked", true, "boughtAt", shops.get("Lidl")));
		ok(cook.post("/api/list/finish", null));

		JsonNode suggestion = help(thighs).get("suggestion");
		assertThat(suggestion.get("shopName").asString()).isEqualTo("Lidl");
		assertThat(suggestion.get("pinned").asBoolean()).isFalse();
		assertThat(suggestion.get("reason").asString()).isEqualTo("Lidl, 1 of the 3 times you’ve bought it");

		JsonNode next = item(addToList(traybake).get("list"), "chicken thighs");
		assertThat(next.get("shopName").asString()).isEqualTo("Lidl");
		assertThat(recipeLine(traybake, 0).get("shopName").asString()).isEqualTo("Lidl");
	}

	private JsonNode recipeLine(JsonNode recipe, int line) {
		return ok(cook.get("/api/recipes/" + recipe.get("id").asString())).get("ingredients").get(line);
	}

	@Test
	void aPinOverridesWhatWasLearnedAndMovesTheListToo() {
		JsonNode traybake = recipe("Traybake", "8 chicken thighs");
		String thighs = ingredientOf(traybake, 0);
		boughtBefore(traybake, thighs, "Lidl", 0);
		boughtBefore(traybake, thighs, "Lidl", 1);
		addToList(traybake);
		assertThat(item(list(), "chicken thighs").get("shopName").asString()).isEqualTo("Lidl");

		ok(cook.put("/api/ingredients/" + thighs + "/shop-pin", json(Map.of("shopId", shops.get("Morrisons")))));

		JsonNode suggestion = help(thighs).get("suggestion");
		assertThat(suggestion.get("shopName").asString()).isEqualTo("Morrisons");
		assertThat(suggestion.get("pinned").asBoolean()).isTrue();
		assertThat(suggestion.get("reason").asString()).isEqualTo("Morrisons, because you pinned it");
		assertThat(item(list(), "chicken thighs").get("shopName").asString()).isEqualTo("Morrisons");

		ok(cook.delete("/api/ingredients/" + thighs + "/shop-pin"));
		assertThat(help(thighs).get("suggestion").get("shopName").asString()).isEqualTo("Lidl");
		assertThat(item(list(), "chicken thighs").get("shopName").asString()).isEqualTo("Lidl");
	}

	@Test
	void changingTheShopOnOneItemDoesNotPinIt() {
		JsonNode traybake = recipe("Traybake", "8 chicken thighs");
		String thighs = ingredientOf(traybake, 0);
		boughtBefore(traybake, thighs, "Lidl", 0);
		JsonNode onList = item(addToList(traybake).get("list"), "chicken thighs");

		patch(onList, Map.of("shopId", shops.get("Aldi")));

		assertThat(item(list(), "chicken thighs").get("shopName").asString()).isEqualTo("Aldi");
		assertThat(help(thighs).get("suggestion").get("shopName").asString()).isEqualTo("Lidl");
		assertThat(purchases(thighs)).isEqualTo(1);
	}

	@Test
	void tickingRecordsAPurchaseAndUntickingRemovesIt() {
		ok(cook.post("/api/list/items", json(Map.of("text", "2 kitchen roll"))));
		JsonNode lemons = item(list(), "kitchen roll");
		String ingredient = lemons.get("ingredientId").asString();

		JsonNode ticked = item(patch(lemons, Map.of("checked", true, "boughtAt", shops.get("Tesco"))), "kitchen roll");
		assertThat(purchases(ingredient)).isEqualTo(1);
		assertThat(ticked.get("recorded").asBoolean()).isTrue();
		assertThat(help(ingredient).get("bought").get(0).get("shopName").asString()).isEqualTo("Tesco");

		patch(ticked, Map.of("checked", false));
		assertThat(purchases(ingredient)).isZero();
		assertThat(help(ingredient).get("bought")).isEmpty();
		assertThat(help(ingredient).get("suggestion").isNull()).isTrue();
	}

	@Test
	void movingATickedItemCorrectsWhereItWasBought() {
		ok(cook.post("/api/list/items", json(Map.of("text", "kitchen roll"))));
		JsonNode lemons = item(patch(item(list(), "kitchen roll"), Map.of("checked", true, "boughtAt", shops.get("Tesco"))), "kitchen roll");

		patch(lemons, Map.of("shopId", shops.get("Aldi")));

		JsonNode bought = help(lemons.get("ingredientId").asString()).get("bought");
		assertThat(bought).hasSize(1);
		assertThat(bought.get(0).get("shopName").asString()).isEqualTo("Aldi");
	}

	@Test
	void withNoShopFinishShopAsksWhereAndKeepsThePurchaseAfterClearing() {
		ok(cook.post("/api/list/items", json(Map.of("text", "kitchen roll"))));
		JsonNode lemons = item(list(), "kitchen roll");
		assertThat(lemons.get("shopId").isNull()).isTrue();
		String ingredient = lemons.get("ingredientId").asString();

		lemons = item(patch(lemons, Map.of("checked", true)), "kitchen roll");
		assertThat(purchases(ingredient)).isZero();
		assertThat(lemons.get("recorded").asBoolean()).as("Finish shop will ask where").isFalse();

		JsonNode finished = ok(cook.post("/api/list/finish", json(Map.of("shops",
				List.of(Map.of("itemId", lemons.get("id").asString(), "shopId", shops.get("Waitrose")))))));
		assertThat(finished.get("cleared").asInt()).isEqualTo(1);
		assertThat(purchases(ingredient)).isEqualTo(1);
		assertThat(help(ingredient).get("suggestion").get("shopName").asString()).isEqualTo("Waitrose");

		ok(cook.post("/api/list/items", json(Map.of("text", "kitchen roll"))));
		assertThat(item(list(), "kitchen roll").get("shopName").asString()).isEqualTo("Waitrose");
	}

	@Test
	void aShopRemovedFromYourShopsIsNoLongerSuggested() {
		JsonNode traybake = recipe("Traybake", "8 chicken thighs");
		String thighs = ingredientOf(traybake, 0);
		boughtBefore(traybake, thighs, "Lidl", 0);
		boughtBefore(traybake, thighs, "Aldi", 30);
		ok(cook.delete("/api/shops/" + shops.get("Lidl")));

		JsonNode help = help(thighs);
		assertThat(help.get("suggestion").get("shopName").asString()).isEqualTo("Aldi");
		assertThat(help.get("bought")).hasSize(2);
	}

	@Test
	void aLockedBrowserCanReadAnIngredientButNotPinIt() {
		JsonNode traybake = recipe("Traybake", "8 chicken thighs");
		String thighs = ingredientOf(traybake, 0);
		ApiClient visitor = new ApiClient(port);

		assertThat(visitor.get("/api/ingredients/" + thighs + "/help").status()).isEqualTo(200);
		assertThat(visitor.put("/api/ingredients/" + thighs + "/shop-pin", json(Map.of("shopId", shops.get("Aldi")))).status())
			.isEqualTo(401);
		assertThat(visitor.delete("/api/ingredients/" + thighs + "/shop-pin").status()).isEqualTo(401);
	}
}
