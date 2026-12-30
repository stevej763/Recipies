package uk.recipes.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import uk.recipes.ai.IdeasService.PhotoQuestion;
import uk.recipes.ai.IdeasService.PhotoReading;
import uk.recipes.photo.TestPhotos;

/** Photo import through the API, with the fake AI reader in place of Claude. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PhotoImportApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	ImportService imports;

	@Autowired
	IdeasService ideas;

	@Value("${recipes.photos.folder}")
	String photoFolder;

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
		jdbc.update("delete from ai_call where purpose = 'photo' and cost_usd >= 1000");
		fake.reset();
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private JsonNode uploaded(ApiClient client) {
		ApiClient.Response response = client.upload("/api/imports/photo", "file", "IMG_0042.jpg", "image/jpeg",
				TestPhotos.phoneJpeg(1000, 1400, 1));
		assertThat(response.status()).as(response.body()).isEqualTo(201);
		return response.json();
	}

	private ApiClient.Response read(String id, Object body) {
		return cook.post("/api/imports/" + id + "/read", body == null ? "" : json(body));
	}

	private static Map<String, Double> box(double x, double y, double w, double h) {
		return Map.of("x", x, "y", y, "width", w, "height", h);
	}

	private static List<String> texts(JsonNode lines) {
		return lines.valueStream().map(l -> l.get("text").asString()).toList();
	}

	private static List<String> toCheck(JsonNode lines) {
		return lines.valueStream().filter(l -> l.get("needsCheck").asBoolean()).map(l -> l.get("text").asString()).toList();
	}

	private PhotoQuestion lastQuestion() {
		return (PhotoQuestion) fake.asked.getLast();
	}

	private boolean filesExist(String photoId) throws Exception {
		try (var files = Files.walk(Path.of(photoFolder))) {
			return files.anyMatch(p -> p.getFileName().toString().startsWith(photoId));
		}
	}

	/** Spending this month as if the limit had been reached. Removed after each test. */
	private void spendTheMonthsAllowance(String householdId) {
		jdbc.update("""
				insert into ai_call (id, household_id, purpose, model, input_tokens, output_tokens, cache_write_tokens,
				  cache_read_tokens, searches, cost_usd, status, created_at)
				values (?::uuid, ?::uuid, 'photo', 'fake', 0, 0, 0, 0, 0, ?, 'ok', now())""",
				UUID.randomUUID().toString(), householdId, new BigDecimal("1000"));
	}

	private String householdOf(ApiClient client) {
		return homeHousehold.id().toString();
	}

	@Test
	void aPhotoIsKeptWithoutItsLocationAndReadOnlyWhenAsked() {
		JsonNode draft = uploaded(cook);
		assertThat(draft.get("kind").asString()).isEqualTo("photo");
		assertThat(draft.get("read").asBoolean()).isFalse();
		assertThat(draft.get("photo").get("width").asInt()).isEqualTo(1000);
		assertThat(fake.asked).isEmpty();

		byte[] served = cook.getBytes("/api/imports/" + draft.get("id").asString() + "/photo").body();
		assertThat(TestPhotos.contains(served, TestPhotos.CAMERA)).isFalse();
		assertThat(TestPhotos.read(served).getHeight()).isEqualTo(1400);
	}

	@Test
	void readsTheWholePhotoWithAIAndRecordsWhatItCost() {
		String id = uploaded(cook).get("id").asString();
		ApiClient.Response response = read(id, null);
		assertThat(response.status()).as(response.body()).isEqualTo(200);
		JsonNode recipe = response.json().get("recipe");
		assertThat(response.json().get("read").asBoolean()).isTrue();
		assertThat(recipe.get("title").asString()).isEqualTo("Halloumi & pepper traybake");
		assertThat(recipe.get("servings").asInt()).isEqualTo(4);
		assertThat(recipe.get("cookMinutes").asInt()).isEqualTo(30);
		assertThat(texts(recipe.get("ingredients"))).containsExactly("2 blocks halloumi", "3 red peppers",
				"½ tsp dried oregano", "2 tbsp harlssa", "1 red onion");
		// The fraction, and the line the reader was unsure of.
		assertThat(toCheck(recipe.get("ingredients"))).containsExactly("½ tsp dried oregano", "2 tbsp harlssa");
		assertThat(recipe.get("readBadly").asBoolean()).isFalse();
		assertThat(recipe.get("steps")).hasSize(2);
		assertThat(cook.get("/api/imports/" + id).json().get("read").asBoolean()).isTrue();

		// Only the cleaned photo was sent, whole.
		PhotoQuestion sent = lastQuestion();
		assertThat(TestPhotos.contains(sent.page(), TestPhotos.CAMERA)).isFalse();
		assertThat(TestPhotos.read(sent.page()).getHeight()).isEqualTo(1400);
		assertThat(sent.ingredients()).isNull();
		assertThat(jdbc.queryForObject("select count(*) from ai_call where household_id = ?::uuid and purpose = 'photo' and status = 'ok' and cost_usd > 0",
				Integer.class, householdOf(cook))).isEqualTo(1);
	}

	@Test
	void sendsEachBoxAsItsOwnPicture() {
		String id = uploaded(cook).get("id").asString();
		JsonNode one = read(id, Map.of("ingredients", box(0.04, 0.17, 0.4, 0.2))).json().get("recipe");
		assertThat(texts(one.get("ingredients"))).hasSize(5);
		assertThat(one.get("steps")).isEmpty();
		PhotoQuestion first = lastQuestion();
		assertThat(TestPhotos.read(first.ingredients()).getWidth()).isEqualTo(400);
		assertThat(TestPhotos.read(first.ingredients()).getHeight()).isEqualTo(280);
		assertThat(first.method()).isNull();
		// Beside the boxes, the whole page goes smaller: it is only for the name and servings.
		assertThat(TestPhotos.read(first.page()).getHeight()).isEqualTo(1024);

		JsonNode two = read(id, Map.of("ingredients", box(0.04, 0.17, 0.4, 0.2), "method", box(0.52, 0.17, 0.46, 0.2)))
			.json().get("recipe");
		assertThat(two.get("steps").valueStream().map(JsonNode::asString).toList())
			.containsExactly("Slice everything and toss with the harissa.", "Roast for 30 minutes.");
		assertThat(TestPhotos.read(lastQuestion().method()).getWidth()).isEqualTo(460);
	}

	@Test
	void aMethodBoxNeedsAnIngredientsBox() {
		String id = uploaded(cook).get("id").asString();
		ApiClient.Response response = read(id, Map.of("method", box(0.5, 0.1, 0.4, 0.3)));
		assertThat(response.status()).isEqualTo(400);
		assertThat(response.json().get("errors").get("ingredients").asString()).isEqualTo("Mark the ingredients before the method.");
		assertThat(read(id, Map.of("ingredients", box(0.5, 0.1, 0, 0.3))).status()).isEqualTo(400);
		assertThat(fake.asked).isEmpty();
	}

	@Test
	void aPhotoWithNoRecipeReadsBadly() {
		fake.answerPhotos(q -> Answer.ok(new PhotoReading(false, null, null, null, null, List.of(), List.of()),
				FakeIdeasService.USAGE));
		String id = uploaded(cook).get("id").asString();
		JsonNode recipe = read(id, null).json().get("recipe");
		assertThat(recipe.get("ingredients")).isEmpty();
		assertThat(recipe.get("readBadly").asBoolean()).isTrue();
	}

	@Test
	void aRefusalOrBadAnswerSaysSoAndKeepsTheDraft() {
		for (Outcome outcome : List.of(Outcome.REFUSED, Outcome.BAD_OUTPUT, Outcome.FAILED)) {
			fake.answerPhotos(q -> Answer.not(outcome, FakeIdeasService.USAGE));
			String id = uploaded(cook).get("id").asString();
			ApiClient.Response response = read(id, null);
			assertThat(response.status()).isEqualTo(503);
			assertThat(response.json().get("detail").asString()).isEqualTo(ImportService.CANT_READ);
			fake.reset();
			assertThat(read(id, null).status()).isEqualTo(200);
		}
		// Each call counted, even those with no answer.
		assertThat(jdbc.queryForObject("select count(*) from ai_call where household_id = ?::uuid and status <> 'ok'",
				Integer.class, householdOf(cook))).isEqualTo(3);
	}

	@Test
	void withNoKeyPhotosAreOffAndNothingIsSent() {
		fake.setOn(false);
		JsonNode status = cook.get("/api/ai").json();
		assertThat(status.get("on").asBoolean()).isFalse();
		ApiClient.Response response = cook.upload("/api/imports/photo", "file", "IMG_0042.jpg", "image/jpeg",
				TestPhotos.phoneJpeg(1000, 1400, 1));
		assertThat(response.status()).isEqualTo(409);
		assertThat(response.json().get("aiOff").asBoolean()).isTrue();
		// Link and pasted text still work.
		assertThat(cook.post("/api/imports/text", json(Map.of("text", "Toast\n2 slices bread"))).status()).isEqualTo(201);
		assertThat(fake.asked).isEmpty();
	}

	@Test
	void theMonthlyLimitStopsReadingUntilNextMonth() {
		String id = uploaded(cook).get("id").asString();
		spendTheMonthsAllowance(householdOf(cook));
		JsonNode status = cook.get("/api/ai").json();
		assertThat(status.get("on").asBoolean()).isTrue();
		assertThat(status.get("limitReached").asBoolean()).isTrue();
		assertThat(status.get("resetsOn").asString()).endsWith("-01");

		ApiClient.Response response = read(id, null);
		assertThat(response.status()).isEqualTo(409);
		assertThat(response.json().get("aiLimit").asBoolean()).isTrue();
		assertThat(response.json().get("detail").asString()).startsWith("This month’s AI allowance has been used up.");
		assertThat(cook.upload("/api/imports/photo", "file", "IMG_0042.jpg", "image/jpeg",
				TestPhotos.phoneJpeg(1000, 1400, 1)).status()).isEqualTo(409);
		assertThat(fake.asked).isEmpty();
	}

	@Test
	void savingKeepsThePhotoAsTheRecipesSourceAndCoverNotADishPhoto() throws Exception {
		JsonNode draft = uploaded(cook);
		String id = draft.get("id").asString();
		String photoId = draft.get("photo").get("id").asString();
		read(id, null);
		ApiClient.Response saved = cook.post("/api/imports/" + id + "/save",
				json(Map.of("title", "Halloumi traybake", "ingredients", List.of("2 blocks halloumi"))));
		assertThat(saved.status()).as(saved.body()).isEqualTo(201);
		JsonNode recipe = saved.json();
		assertThat(recipe.get("sourcePhotoId").asString()).isEqualTo(photoId);
		assertThat(recipe.get("coverPhotoId").asString()).isEqualTo(photoId);
		assertThat(recipe.get("coverPicked").asBoolean()).isFalse();
		assertThat(cook.get("/api/recipes").json().get(0).get("coverPhotoId").asString()).isEqualTo(photoId);
		assertThat(cook.getBytes("/api/photos/" + photoId).statusCode()).isEqualTo(200);
		assertThat(cook.getBytes("/api/photos/" + photoId + "?size=small").statusCode()).isEqualTo(200);
		assertThat(cook.get("/api/imports/" + id).status()).isEqualTo(404);
		assertThat(filesExist(photoId)).isTrue();
		assertThat(jdbc.queryForObject("select kind from photo where id = ?::uuid", String.class, photoId)).isEqualTo("source");
	}

	@Test
	void aDishPhotoTakesOverTheCoverFromThePagePhoto() {
		String id = uploaded(cook).get("id").asString();
		read(id, null);
		String recipeId = cook.post("/api/imports/" + id + "/save",
				json(Map.of("title", "Halloumi traybake", "ingredients", List.of("2 blocks halloumi")))).json().get("id").asString();
		String cookId = cook.post("/api/recipes/" + recipeId + "/cooks", "").json().get("id").asString();
		ApiClient.Response dish = cook.upload("/api/cooks/" + cookId + "/photos", "file", "IMG_0043.jpg", "image/jpeg",
				TestPhotos.phoneJpeg(100, 100, 1));
		assertThat(dish.status()).as(dish.body()).isEqualTo(201);
		String dishId = dish.json().get("id").asString();
		assertThat(cook.get("/api/recipes/" + recipeId).json().get("coverPhotoId").asString()).isEqualTo(dishId);
		assertThat(cook.get("/api/recipes").json().get(0).get("coverPhotoId").asString()).isEqualTo(dishId);
	}

	@Test
	void discardingADraftDeletesItsPhoto() throws Exception {
		JsonNode draft = uploaded(cook);
		String photoId = draft.get("photo").get("id").asString();
		assertThat(filesExist(photoId)).isTrue();
		assertThat(cook.delete("/api/imports/" + draft.get("id").asString()).status()).isEqualTo(204);
		assertThat(filesExist(photoId)).isFalse();
		assertThat(cook.get("/api/imports/" + draft.get("id").asString() + "/photo").status()).isEqualTo(404);
	}

	@Test
	void aDraftLeftForSevenDaysGoesWithItsPhoto() throws Exception {
		JsonNode draft = uploaded(cook);
		String photoId = draft.get("photo").get("id").asString();
		jdbc.update("update import_draft set created_at = ? where id = ?::uuid",
				Timestamp.from(Instant.now().minus(Duration.ofDays(7)).minusSeconds(60)), draft.get("id").asString());
		imports.deleteOldDrafts();
		assertThat(filesExist(photoId)).isFalse();
	}

	@Test
	void aLockedBrowserCantUploadOrReadAPhoto() {
		String id = uploaded(cook).get("id").asString();
		ApiClient visitor = new ApiClient(port);
		assertThat(visitor.upload("/api/imports/photo", "file", "IMG_0042.jpg", "image/jpeg", TestPhotos.phoneJpeg(100, 140, 1))
			.status()).isEqualTo(401);
		assertThat(visitor.post("/api/imports/" + id + "/read", "").status()).isEqualTo(401);
		assertThat(fake.asked).isEmpty();
	}

	@Test
	void onlyAPhotoCanBeRead() {
		String id = cook.post("/api/imports/text", json(Map.of("text", "Toast\n2 slices bread"))).json().get("id").asString();
		assertThat(read(id, null).status()).isEqualTo(409);
	}

	@Test
	void refusesSomethingThatIsntAPhoto() {
		ApiClient.Response response = cook.upload("/api/imports/photo", "file", "recipe.pdf", "application/pdf",
				"%PDF-1.7".getBytes());
		assertThat(response.status()).isEqualTo(415);
	}
}
