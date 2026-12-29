package uk.recipes.cooking;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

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
import uk.recipes.TestcontainersConfiguration;
import uk.recipes.photo.TestPhotos;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CookingApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	@Value("${recipes.photos.folder}")
	String photoFolder;

	ApiClient cook;
	String recipeId;

	@BeforeEach
	void signUpAndAddARecipe() {
		cook = ApiClient.newAccount(port);
		recipeId = createRecipe(cook, "Gochujang chicken traybake");
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private static String createRecipe(ApiClient client, String title) {
		ApiClient.Response created = client.post("/api/recipes", json(Map.of("title", title, "servings", 4)));
		assertThat(created.status()).as(created.body()).isEqualTo(201);
		return created.json().get("id").asString();
	}

	private JsonNode recipe() {
		ApiClient.Response response = cook.get("/api/recipes/" + recipeId);
		assertThat(response.status()).as(response.body()).isEqualTo(200);
		return response.json();
	}

	private JsonNode madeIt(String body) {
		ApiClient.Response response = cook.post("/api/recipes/" + recipeId + "/cooks", body);
		assertThat(response.status()).as(response.body()).isEqualTo(201);
		return response.json();
	}

	private ApiClient.Response update(String cookId, String cookedOn, String makeAgain, String note) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("cookedOn", cookedOn);
		body.put("makeAgain", makeAgain);
		body.put("nextTimeNote", note);
		return cook.patch("/api/cooks/" + cookId, json(body));
	}

	private JsonNode upload(ApiClient client, String cookId, byte[] photo) {
		ApiClient.Response response = client.upload("/api/cooks/" + cookId + "/photos", "file", "IMG_0042.jpg",
				"image/jpeg", photo);
		assertThat(response.status()).as(response.body()).isEqualTo(201);
		return response.json();
	}

	private List<String> titles(String show) {
		List<String> titles = new ArrayList<>();
		cook.get("/api/recipes?show=" + show).json().forEach(r -> titles.add(r.get("title").asString()));
		return titles;
	}

	@Test
	void iMadeThisMovesARecipeToMadeWithTodaysDate() {
		createRecipe(cook, "Mapo tofu");
		assertThat(titles("made")).isEmpty();
		assertThat(titles("not-made")).containsExactlyInAnyOrder("Gochujang chicken traybake", "Mapo tofu");

		JsonNode logged = madeIt("");
		LocalDate today = LocalDate.now(ZoneId.of("Europe/London"));
		assertThat(logged.get("cookedOn").asString()).isEqualTo(today.toString());
		assertThat(logged.get("makeAgain").isNull()).isTrue();
		assertThat(logged.get("photos")).isEmpty();

		assertThat(titles("made")).containsExactly("Gochujang chicken traybake");
		assertThat(titles("not-made")).containsExactly("Mapo tofu");
		JsonNode summary = cook.get("/api/recipes?show=made").json().get(0);
		assertThat(summary.get("timesMade").asInt()).isEqualTo(1);
		assertThat(summary.get("lastMadeOn").asString()).isEqualTo(today.toString());

		JsonNode recipe = recipe();
		assertThat(recipe.get("timesMade").asInt()).isEqualTo(1);
		assertThat(recipe.get("lastMadeOn").asString()).isEqualTo(today.toString());
		assertThat(recipe.get("cooks")).hasSize(1);
		assertThat(recipe.get("cooks").get(0).get("id").asString()).isEqualTo(logged.get("id").asString());
		assertThat(recipe.get("nextTime").isNull()).isTrue();
		assertThat(recipe.get("coverPhotoId").isNull()).isTrue();
	}

	@Test
	void takesTheAppsOwnDateAndPortions() {
		JsonNode logged = madeIt(json(Map.of("cookedOn", "2026-12-02", "servings", 6)));
		assertThat(logged.get("cookedOn").asString()).isEqualTo("2026-12-02");
		assertThat(logged.get("servings").asInt()).isEqualTo(6);

		ApiClient.Response future = cook.post("/api/recipes/" + recipeId + "/cooks",
				json(Map.of("cookedOn", LocalDate.now().plusDays(5).toString())));
		assertThat(future.status()).isEqualTo(400);
		assertThat(future.json().get("errors").get("cookedOn").asString()).isEqualTo("That date hasn’t happened yet.");
	}

	@Test
	void makeItAgainAndANoteCanBeAddedAndTheLatestNoteShowsOnTheRecipe() {
		String older = madeIt(json(Map.of("cookedOn", "2026-11-09"))).get("id").asString();
		String newer = madeIt(json(Map.of("cookedOn", "2026-12-02"))).get("id").asString();

		ApiClient.Response first = update(older, "2026-11-09", "good", "  A bit salty. Less soy next time. ");
		assertThat(first.status()).as(first.body()).isEqualTo(200);
		assertThat(first.json().get("makeAgain").asString()).isEqualTo("good");
		assertThat(first.json().get("nextTimeNote").asString()).isEqualTo("A bit salty. Less soy next time.");
		// The newer cook has no note yet, so the older one's shows.
		assertThat(recipe().get("nextTime").get("note").asString()).isEqualTo("A bit salty. Less soy next time.");
		assertThat(recipe().get("nextTime").get("cookedOn").asString()).isEqualTo("2026-11-09");

		update(newer, "2026-12-02", "favourite", "Cut the sweet potato smaller.");
		JsonNode recipe = recipe();
		assertThat(recipe.get("nextTime").get("note").asString()).isEqualTo("Cut the sweet potato smaller.");
		assertThat(recipe.get("cooks").valueStream().map(c -> c.get("makeAgain").asString()))
			.containsExactly("favourite", "good");

		// Moving the newer cook's date back puts it second, so the other note is now the latest.
		ApiClient.Response moved = update(newer, "2026-10-01", "favourite", "Cut the sweet potato smaller.");
		assertThat(moved.json().get("cookedOn").asString()).isEqualTo("2026-10-01");
		recipe = recipe();
		assertThat(recipe.get("lastMadeOn").asString()).isEqualTo("2026-11-09");
		assertThat(recipe.get("nextTime").get("note").asString()).isEqualTo("A bit salty. Less soy next time.");

		// Null clears.
		update(older, "2026-11-09", null, "  ");
		JsonNode cleared = recipe().get("cooks").get(0);
		assertThat(cleared.get("makeAgain").isNull()).isTrue();
		assertThat(cleared.get("nextTimeNote").isNull()).isTrue();
		assertThat(recipe().get("nextTime").get("note").asString()).isEqualTo("Cut the sweet potato smaller.");

		ApiClient.Response bad = update(older, "2026-11-09", "maybe", null);
		assertThat(bad.status()).isEqualTo(400);
		assertThat(bad.json().get("errors").get("makeAgain").asString()).isEqualTo("Choose Not again, Good or Favourite.");
		ApiClient.Response noDate = update(older, null, null, null);
		assertThat(noDate.json().get("errors").get("cookedOn").asString()).isEqualTo("Choose a date.");
	}

	@Test
	void aPhonePhotoUploadsAndCarriesNoLocationData() {
		String cookId = madeIt("").get("id").asString();
		byte[] phone = TestPhotos.phoneJpeg(800, 600, 6);
		assertThat(TestPhotos.contains(phone, TestPhotos.CAMERA)).isTrue();

		JsonNode photo = upload(cook, cookId, phone);
		String photoId = photo.get("id").asString();
		assertThat(photo.get("width").asInt()).isEqualTo(600); // turned upright
		assertThat(photo.get("height").asInt()).isEqualTo(800);

		for (String size : new String[] { "large", "small" }) {
			HttpResponse<byte[]> served = cook.getBytes("/api/photos/" + photoId + "?size=" + size);
			assertThat(served.statusCode()).isEqualTo(200);
			assertThat(served.headers().firstValue("Content-Type")).hasValue("image/jpeg");
			assertThat(served.headers().firstValue("Cache-Control").orElse("")).contains("private").contains("no-cache");
			assertThat(TestPhotos.hasApp1(served.body())).isFalse();
			assertThat(TestPhotos.contains(served.body(), "Exif")).isFalse();
			assertThat(TestPhotos.contains(served.body(), TestPhotos.CAMERA)).isFalse();
		}
		assertThat(TestPhotos.read(cook.getBytes("/api/photos/" + photoId).body()).getHeight()).isEqualTo(800);

		// Stored files carry nothing either.
		String key = jdbc.queryForObject("select storage_key from photo where id = ?::uuid", String.class, photoId);
		Path stored = Path.of(photoFolder, key + "-large.jpg");
		assertThat(stored).exists();
		try {
			assertThat(TestPhotos.contains(Files.readAllBytes(stored), TestPhotos.CAMERA)).isFalse();
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}

		JsonNode recipe = recipe();
		assertThat(recipe.get("cooks").get(0).get("photos").get(0).get("id").asString()).isEqualTo(photoId);
		assertThat(recipe.get("coverPhotoId").asString()).isEqualTo(photoId);
		assertThat(recipe.get("coverPicked").asBoolean()).isFalse();
		assertThat(cook.get("/api/recipes").json().get(0).get("coverPhotoId").asString()).isEqualTo(photoId);
	}

	@Test
	void theBrowserAsksBeforeUsingItsCopyOfAPhoto() {
		String cookId = madeIt("").get("id").asString();
		String photoId = upload(cook, cookId, TestPhotos.phoneJpeg(100, 100, 1)).get("id").asString();
		HttpResponse<byte[]> first = cook.getBytes("/api/photos/" + photoId);
		String etag = first.headers().firstValue("ETag").orElseThrow();

		assertThat(cook.getBytes("/api/photos/" + photoId, "If-None-Match", etag).statusCode()).isEqualTo(304);

		ApiClient other = ApiClient.newAccount(port);
		assertThat(other.getBytes("/api/photos/" + photoId, "If-None-Match", etag).statusCode()).isEqualTo(404);
		assertThat(new ApiClient(port).getBytes("/api/photos/" + photoId, "If-None-Match", etag).statusCode()).isEqualTo(401);
	}

	@Test
	void theNewestDishPhotoIsTheCoverUnlessAnotherIsPicked() {
		String older = madeIt(json(Map.of("cookedOn", "2026-11-09"))).get("id").asString();
		String newer = madeIt(json(Map.of("cookedOn", "2026-12-02"))).get("id").asString();
		String fromNewer = upload(cook, newer, TestPhotos.phoneJpeg(64, 48, 1)).get("id").asString();
		String fromOlder = upload(cook, older, TestPhotos.phoneJpeg(64, 48, 1)).get("id").asString();
		// Added later, but to the older cook: the newer cook's photo stays the cover.
		assertThat(recipe().get("coverPhotoId").asString()).isEqualTo(fromNewer);

		ApiClient.Response picked = cook.put("/api/recipes/" + recipeId + "/cover", json(Map.of("photoId", fromOlder)));
		assertThat(picked.status()).as(picked.body()).isEqualTo(200);
		assertThat(picked.json().get("coverPhotoId").asString()).isEqualTo(fromOlder);
		assertThat(picked.json().get("coverPicked").asBoolean()).isTrue();
		assertThat(cook.get("/api/recipes").json().get(0).get("coverPhotoId").asString()).isEqualTo(fromOlder);

		// Editing the recipe keeps the cover.
		JsonNode recipe = recipe();
		ApiClient.Response edited = cook.put("/api/recipes/" + recipeId,
				json(Map.of("title", "Traybake", "version", recipe.get("version").asLong())));
		assertThat(edited.json().get("coverPhotoId").asString()).isEqualTo(fromOlder);

		// Deleting the picked photo goes back to the newest.
		assertThat(cook.delete("/api/photos/" + fromOlder).status()).isEqualTo(204);
		assertThat(cook.getBytes("/api/photos/" + fromOlder).statusCode()).isEqualTo(404);
		assertThat(recipe().get("coverPhotoId").asString()).isEqualTo(fromNewer);
		assertThat(recipe().get("coverPicked").asBoolean()).isFalse();

		// Only this recipe's photos can be picked.
		String otherRecipe = createRecipe(cook, "Mapo tofu");
		ApiClient.Response wrong = cook.put("/api/recipes/" + otherRecipe + "/cover", json(Map.of("photoId", fromNewer)));
		assertThat(wrong.status()).isEqualTo(400);
		assertThat(wrong.json().get("errors").get("photoId").asString()).isEqualTo("Choose one of this recipe’s photos.");

		Map<String, Object> clear = new LinkedHashMap<>();
		clear.put("photoId", null);
		assertThat(cook.put("/api/recipes/" + recipeId + "/cover", json(clear)).json().get("coverPicked").asBoolean()).isFalse();
	}

	@Test
	void deletingACookTakesItsPhotosAndFilesWithIt() throws IOException {
		String cookId = madeIt("").get("id").asString();
		String photoId = upload(cook, cookId, TestPhotos.phoneJpeg(64, 48, 1)).get("id").asString();
		String key = jdbc.queryForObject("select storage_key from photo where id = ?::uuid", String.class, photoId);
		Path folder = Path.of(photoFolder, key).getParent();
		assertThat(filesFor(folder, photoId)).hasSize(2);

		assertThat(cook.delete("/api/cooks/" + cookId).status()).isEqualTo(204);

		assertThat(filesFor(folder, photoId)).isEmpty();
		assertThat(cook.getBytes("/api/photos/" + photoId).statusCode()).isEqualTo(404);
		JsonNode recipe = recipe();
		assertThat(recipe.get("timesMade").asInt()).isZero();
		assertThat(recipe.get("coverPhotoId").isNull()).isTrue();
		assertThat(titles("made")).isEmpty();
		assertThat(cook.delete("/api/cooks/" + cookId).status()).isEqualTo(404);
	}

	@Test
	void refusesFilesThatAreNotPhotosOrTooBig() {
		String cookId = madeIt("").get("id").asString();
		ApiClient.Response gif = cook.upload("/api/cooks/" + cookId + "/photos", "file", "photo.jpg", "image/jpeg",
				"GIF89a pretending".getBytes());
		assertThat(gif.status()).isEqualTo(415);
		assertThat(gif.contentType()).startsWith("application/problem+json");
		assertThat(gif.json().get("errors").get("file").asString()).isEqualTo("Use a JPEG, PNG or WebP photo.");

		ApiClient.Response big = cook.upload("/api/cooks/" + cookId + "/photos", "file", "big.jpg", "image/jpeg",
				new byte[11 * 1024 * 1024]);
		assertThat(big.status()).isEqualTo(413);
		assertThat(big.json().get("errors").get("file").asString()).isEqualTo("That photo is over 10 MB. Try a smaller one.");

		ApiClient.Response none = cook.upload("/api/cooks/" + cookId + "/photos", "other", "x.jpg", "image/jpeg", new byte[] { 1 });
		assertThat(none.status()).isEqualTo(400);
		assertThat(recipe().get("cooks").get(0).get("photos")).isEmpty();
	}

	@Test
	void anotherHouseholdGets404ForEveryPartOfTheLog() {
		String cookId = madeIt("").get("id").asString();
		String photoId = upload(cook, cookId, TestPhotos.phoneJpeg(64, 48, 1)).get("id").asString();
		ApiClient other = ApiClient.newAccount(port);

		assertThat(other.post("/api/recipes/" + recipeId + "/cooks", "").status()).isEqualTo(404);
		assertThat(other.patch("/api/cooks/" + cookId, json(Map.of("cookedOn", "2026-12-01"))).status()).isEqualTo(404);
		assertThat(other.delete("/api/cooks/" + cookId).status()).isEqualTo(404);
		assertThat(other.upload("/api/cooks/" + cookId + "/photos", "file", "a.jpg", "image/jpeg",
				TestPhotos.phoneJpeg(10, 10, 1)).status()).isEqualTo(404);
		assertThat(other.getBytes("/api/photos/" + photoId).statusCode()).isEqualTo(404);
		assertThat(other.delete("/api/photos/" + photoId).status()).isEqualTo(404);
		assertThat(other.put("/api/recipes/" + recipeId + "/cover", json(Map.of("photoId", photoId))).status()).isEqualTo(404);

		JsonNode recipe = recipe();
		assertThat(recipe.get("cooks")).hasSize(1);
		assertThat(recipe.get("cooks").get(0).get("photos")).hasSize(1);
		assertThat(new ApiClient(port).getBytes("/api/photos/" + photoId).statusCode()).isEqualTo(401);
	}

	@Test
	void aDeletedRecipeCantBeLoggedButKeepsItsLog() {
		String cookId = madeIt("").get("id").asString();
		assertThat(cook.delete("/api/recipes/" + recipeId).status()).isEqualTo(204);
		assertThat(cook.post("/api/recipes/" + recipeId + "/cooks", "").status()).isEqualTo(404);
		assertThat(update(cookId, "2026-12-01", null, null).status()).isEqualTo(404);

		ApiClient.Response restored = cook.post("/api/recipes/" + recipeId + "/restore", null);
		assertThat(restored.json().get("timesMade").asInt()).isEqualTo(1);
	}

	@Test
	void readsWebPAndPng() throws IOException {
		String cookId = madeIt("").get("id").asString();
		byte[] webp;
		try (var in = getClass().getResourceAsStream("/photos/dish.webp")) {
			webp = in.readAllBytes();
		}
		assertThat(cook.upload("/api/cooks/" + cookId + "/photos", "file", "dish.webp", "image/webp", webp).status())
			.isEqualTo(201);
		assertThat(cook.upload("/api/cooks/" + cookId + "/photos", "file", "dish.png", "image/png",
				TestPhotos.png(TestPhotos.halves(30, 20))).status()).isEqualTo(201);
		assertThat(recipe().get("cooks").get(0).get("photos")).hasSize(2);
	}

	private static List<Path> filesFor(Path folder, String photoId) throws IOException {
		if (!Files.isDirectory(folder)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(folder)) {
			return files.filter(f -> f.getFileName().toString().startsWith(photoId)).toList();
		}
	}
}
