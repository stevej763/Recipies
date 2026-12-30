package uk.recipes.ingredient;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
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
import uk.recipes.TestHome;
import uk.recipes.auth.HomeHousehold;
import uk.recipes.TestcontainersConfiguration;
import uk.recipes.ai.FakeIdeasService;
import uk.recipes.ai.IdeasService;
import uk.recipes.ai.IdeasService.Answer;
import uk.recipes.ai.IdeasService.Outcome;
import uk.recipes.ai.IdeasService.Part;
import uk.recipes.ai.IdeasService.SwapIdea;
import uk.recipes.ai.IdeasService.SwapQuestion;

/** Milestone 11: swaps and places from AI, through the fake. Bad output, refusals, no key and the limit. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class IngredientIdeasApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	IdeasService ideas;

	FakeIdeasService fake;

	@Autowired
	TestHome testHome;

	@Autowired
	HomeHousehold homeHousehold;

	ApiClient cook;

	@BeforeEach
	void signUp() {
		fake = (FakeIdeasService) ideas;
		fake.reset();
		cook = testHome.resetAndUnlock(port);
	}

	@AfterEach
	void forgetBigSpending() {
		jdbc.update("delete from ai_call where cost_usd >= 1000");
		fake.reset();
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private JsonNode ok(ApiClient.Response response) {
		assertThat(response.status()).as(response.body()).isBetween(200, 299);
		return response.json();
	}

	private JsonNode recipe(String title, String... lines) {
		return ok(cook.post("/api/recipes", json(Map.of("title", title, "servings", 4, "ingredients", List.of(lines)))));
	}

	private static String ingredient(JsonNode recipe, int i) {
		return recipe.get("ingredients").get(i).get("ingredientId").asString();
	}

	private ApiClient.Response askIdeas(String ingredientId, JsonNode recipe) {
		return cook.post("/api/ingredients/" + ingredientId + "/ideas?recipeId=" + recipe.get("id").asString(), "");
	}

	private ApiClient.Response askPlaces(String ingredientId) {
		return cook.post("/api/ingredients/" + ingredientId + "/places", "");
	}

	private static List<String> names(JsonNode swaps) {
		List<String> out = new ArrayList<>();
		swaps.forEach(s -> out.add(s.get("name").asString()));
		return out;
	}

	private String household() {
		return homeHousehold.id().toString();
	}

	@Test
	void askingForIdeasAddsUncheckedAISwapsAfterTheBuiltInOnes() {
		JsonNode traybake = recipe("Gochujang traybake", "8 chicken thighs", "3 tbsp gochujang");
		ok(cook.post("/api/cupboard", json(Map.of("name", "lemon"))));
		fake.answerSwaps(q -> Answer.ok(List.of(
				new SwapIdea("Harissa and honey", "Use the same amount", "less funky, more smoky", List.of("Sesame", "soya"),
						List.of(new Part("harissa", 1.0), new Part("honey", 0.25))),
				// Already a built-in swap, so it isn't added twice.
				new SwapIdea("Sriracha and white miso", "Use the same amount", null, List.of(), List.of(new Part("sriracha", null))),
				// Uses only the ingredient itself: not a swap.
				new SwapIdea("More gochujang", "Use more", null, List.of(), List.of(new Part("gochujang", null)))),
				FakeIdeasService.USAGE));

		JsonNode help = ok(askIdeas(ingredient(traybake, 1), traybake));

		// Asked about only the ingredient, its line and title, and the cupboard.
		SwapQuestion asked = (SwapQuestion) fake.asked.getFirst();
		assertThat(asked).isEqualTo(new SwapQuestion("gochujang", "3 tbsp gochujang", "Gochujang traybake", List.of("lemons")));

		assertThat(names(help.get("swaps"))).containsExactly("Chilli flakes, soy sauce and honey", "Sriracha and white miso",
				"Harissa and honey");
		JsonNode ai = help.get("swaps").get(2);
		assertThat(ai.get("origin").asString()).isEqualTo("ai");
		assertThat(ai.get("worked").asBoolean()).isFalse();
		assertThat(ai.get("how").asString()).isEqualTo("Use the same amount");
		assertThat(ai.get("effect").asString()).isEqualTo("less funky, more smoky");
		assertThat(ai.get("allergen").asString()).isEqualTo("May add sesame and soya. Check the label.");
		assertThat(ai.get("needs").toString()).contains("harissa", "honey");
		assertThat(help.get("ideasAskedOn").asString()).isNotEmpty();

		// It can be used like any other swap, and marked as worked.
		String swapId = ai.get("id").asString();
		assertThat(cook.put("/api/recipes/" + traybake.get("id").asString() + "/swaps/" + ingredient(traybake, 1),
				json(Map.of("substitutionId", swapId))).status()).isEqualTo(204);
		assertThat(cook.put("/api/substitutions/" + swapId + "/verdict", json(Map.of("worked", true))).status()).isEqualTo(204);
	}

	@Test
	void askingAgainWithin90DaysReusesTheAnswer() {
		JsonNode traybake = recipe("Gochujang traybake", "3 tbsp gochujang");
		ok(askIdeas(ingredient(traybake, 0), traybake));
		JsonNode again = ok(askIdeas(ingredient(traybake, 0), traybake));
		assertThat(fake.asked).hasSize(1);
		assertThat(names(again.get("swaps"))).containsOnlyOnce("Lemon juice and a pinch of sugar");

		// After 90 days, the AI swaps are hidden and it asks again.
		jdbc.update("update ai_answer set created_at = now() - interval '91 days' where household_id = ?::uuid", UUID.fromString(household()));
		jdbc.update("update substitution set created_at = now() - interval '91 days' where household_id = ?::uuid and origin = 'ai'",
				UUID.fromString(household()));
		JsonNode before = ok(cook.get("/api/ingredients/" + ingredient(traybake, 0) + "/help"));
		assertThat(before.get("ideasAskedOn").isNull()).isTrue();
		assertThat(names(before.get("swaps"))).doesNotContain("Lemon juice and a pinch of sugar");
		ok(askIdeas(ingredient(traybake, 0), traybake));
		assertThat(fake.asked).hasSize(2);
	}

	@Test
	void aRefusalOrBadOutputSaysNoIdeasAndKeepsTheBuiltInHelp() {
		JsonNode traybake = recipe("Gochujang traybake", "3 tbsp gochujang");
		for (Outcome outcome : List.of(Outcome.REFUSED, Outcome.BAD_OUTPUT, Outcome.FAILED)) {
			fake.answerSwaps(q -> Answer.not(outcome, FakeIdeasService.USAGE));
			ApiClient.Response response = askIdeas(ingredient(traybake, 0), traybake);
			assertThat(response.status()).isEqualTo(503);
			assertThat(response.json().get("detail").asString()).isEqualTo(IngredientIdeas.NO_IDEAS);
		}
		fake.answerPlaces(q -> Answer.not(Outcome.REFUSED, FakeIdeasService.USAGE));
		assertThat(askPlaces(ingredient(traybake, 0)).status()).isEqualTo(503);

		JsonNode help = ok(cook.get("/api/ingredients/" + ingredient(traybake, 0) + "/help"));
		assertThat(names(help.get("swaps"))).containsExactly("Chilli flakes, soy sauce and honey", "Sriracha and white miso");
		assertThat(help.get("stocked")).isNotEmpty();
		assertThat(help.get("ideasAskedOn").isNull()).as("nothing was saved, so it can be asked again").isTrue();
		// Each failed call was still recorded, with its cost.
		assertThat(jdbc.queryForObject("select count(*) from ai_call where household_id = ?::uuid and status in ('refused', 'bad_output', 'failed')",
				Integer.class, UUID.fromString(household()))).isEqualTo(4);
	}

	@Test
	void placesComeWithTheirSourcesAndAreReused() {
		JsonNode traybake = recipe("Fattoush", "1 tbsp sumac");
		JsonNode help = ok(askPlaces(ingredient(traybake, 0)));
		assertThat(fake.asked).containsExactly("sumac");
		JsonNode places = help.get("aiPlaces");
		assertThat(places.get("places").get(0).get("name").asString()).isEqualTo("Example World Foods");
		assertThat(places.get("places").get(0).get("url").asString()).isEqualTo("https://example.com/shop/sumac");
		assertThat(places.get("sources").get(0).get("url").asString()).isEqualTo("https://example.com/shop/sumac");
		assertThat(places.get("askedOn").asString()).isNotEmpty();

		ok(askPlaces(ingredient(traybake, 0)));
		assertThat(fake.asked).hasSize(1);
		assertThat(ok(cook.get("/api/ingredients/" + ingredient(traybake, 0) + "/help")).get("aiPlaces").get("places"))
			.hasSize(1);
	}

	@Test
	void withNoKeyNothingIsAskedAndTheGuideStillWorks() {
		fake.setOn(false);
		JsonNode traybake = recipe("Gochujang traybake", "3 tbsp gochujang");
		assertThat(ok(cook.get("/api/ai")).get("on").asBoolean()).isFalse();
		ApiClient.Response response = askIdeas(ingredient(traybake, 0), traybake);
		assertThat(response.status()).isEqualTo(409);
		assertThat(response.json().get("aiOff").asBoolean()).isTrue();
		assertThat(askPlaces(ingredient(traybake, 0)).status()).isEqualTo(409);
		assertThat(fake.asked).isEmpty();
		assertThat(ok(cook.get("/api/ingredients/" + ingredient(traybake, 0) + "/help")).get("swaps")).hasSize(2);
	}

	@Test
	void theMonthlyLimitStopsAskingAndEverythingElseWorks() {
		JsonNode traybake = recipe("Gochujang traybake", "3 tbsp gochujang");
		jdbc.update("""
				insert into ai_call (id, household_id, purpose, model, input_tokens, output_tokens, cache_write_tokens,
				  cache_read_tokens, searches, cost_usd, status, created_at)
				values (?::uuid, ?::uuid, 'swaps', 'fake', 0, 0, 0, 0, 0, ?, 'ok', now())""",
				UUID.randomUUID().toString(), household(), new BigDecimal("1000"));
		ApiClient.Response response = askIdeas(ingredient(traybake, 0), traybake);
		assertThat(response.status()).isEqualTo(409);
		assertThat(response.json().get("aiLimit").asBoolean()).isTrue();
		assertThat(fake.asked).isEmpty();
		assertThat(ok(cook.get("/api/ingredients/" + ingredient(traybake, 0) + "/help")).get("swaps")).hasSize(2);
		assertThat(ok(cook.post("/api/list/recipes", json(Map.of("recipeId", traybake.get("id").asString(), "servings", 4))))).isNotNull();
	}

	@Test
	void aLockedBrowserCannotAskTheAi() {
		JsonNode traybake = recipe("Gochujang traybake", "3 tbsp gochujang");
		ApiClient visitor = new ApiClient(port);
		assertThat(visitor.post("/api/ingredients/" + ingredient(traybake, 0) + "/ideas?recipeId=" + traybake.get("id").asString(), "")
			.status()).isEqualTo(401);
		assertThat(visitor.post("/api/ingredients/" + ingredient(traybake, 0) + "/places", "").status()).isEqualTo(401);
		assertThat(fake.asked).isEmpty();
	}

	@Test
	void allergenNotesNeverPromiseSafety() {
		assertThat(IngredientIdeas.allergenNote(List.of())).isNull();
		assertThat(IngredientIdeas.allergenNote(List.of("cereals containing gluten"))).isEqualTo("May add gluten. Check the label.");
		assertThat(IngredientIdeas.allergenNote(List.of("milk", "eggs", "tree nuts")))
			.isEqualTo("May add milk, egg and tree nuts. Check the label.");
	}
}
