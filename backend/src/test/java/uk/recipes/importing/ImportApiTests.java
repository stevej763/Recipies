package uk.recipes.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.ApiClient;
import uk.recipes.TestcontainersConfiguration;
import uk.recipes.photo.TestPhotos;

@Import({ TestcontainersConfiguration.class, ImportApiTests.SiteForTests.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ImportApiTests {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static HttpServer site;

	/** A fetcher like the real one, except it may also reach the test site on 127.0.0.1. */
	@TestConfiguration
	static class SiteForTests {

		@Bean(destroyMethod = "close")
		@Primary
		PageFetcher fetcherForTests() {
			InetAddress testSite = InetAddress.getLoopbackAddress();
			return new PageFetcher(a -> a.equals(testSite) || AddressPolicy.isPublic(a), InetAddress::getAllByName,
					Duration.ofSeconds(10), 5L * 1024 * 1024, 5);
		}
	}

	@BeforeAll
	static void startSite() throws IOException {
		site = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		for (String page : List.of("jsonld-graph.html", "microdata.html", "no-recipe.html")) {
			site.createContext("/" + page, exchange -> {
				try (InputStream in = ImportApiTests.class.getResourceAsStream("/pages/" + page)) {
					byte[] body = in.readAllBytes();
					exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
					exchange.sendResponseHeaders(200, body.length);
					try (OutputStream out = exchange.getResponseBody()) {
						out.write(body);
					}
				}
			});
		}
		site.createContext("/dish.jpg", exchange -> {
			byte[] body = TestPhotos.phoneJpeg(800, 600, 1);
			exchange.getResponseHeaders().set("Content-Type", "image/jpeg");
			exchange.sendResponseHeaders(200, body.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
		});
		for (String[] page : new String[][] { { "/with-picture.html", "/dish.jpg" }, { "/missing-picture.html", "/gone.jpg" },
				{ "/private-picture.html", "http://169.254.169.254/dish.jpg" } }) {
			site.createContext(page[0], exchange -> {
				byte[] body = """
						<html><head><script type="application/ld+json">
						{"@type": "Recipe", "name": "Pea risotto", "image": {"@type": "ImageObject", "url": "%s"},
						 "recipeIngredient": ["300g risotto rice", "200g frozen peas"]}
						</script></head><body></body></html>""".formatted(page[1]).getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
				exchange.sendResponseHeaders(200, body.length);
				try (OutputStream out = exchange.getResponseBody()) {
					out.write(body);
				}
			});
		}
		site.createContext("/to-metadata", exchange -> {
			exchange.getResponseHeaders().set("Location", "http://169.254.169.254/latest/meta-data/");
			exchange.sendResponseHeaders(301, -1);
			exchange.close();
		});
		site.createContext("/huge", exchange -> {
			exchange.getResponseHeaders().set("Content-Type", "text/html");
			exchange.sendResponseHeaders(200, 0);
			byte[] chunk = new byte[64 * 1024];
			try (OutputStream out = exchange.getResponseBody()) {
				for (int i = 0; i < 100; i++) { // 6.4 MB
					out.write(chunk);
				}
			}
			catch (IOException e) {
				// the app hung up at 5 MB, as it should
			}
		});
		site.start();
	}

	@AfterAll
	static void stopSite() {
		site.stop(0);
	}

	private static String at(String path) {
		return "http://127.0.0.1:" + site.getAddress().getPort() + path;
	}

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	ImportService imports;

	@Value("${recipes.photos.folder}")
	String photoFolder;

	ApiClient cook;

	@BeforeEach
	void signUp() {
		cook = ApiClient.newAccount(port);
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	private ApiClient.Response importLink(String url) {
		return cook.post("/api/imports/link", json(Map.of("url", url)));
	}

	@Test
	void aPageWithJsonLdFillsADraftAndSavingMakesTheRecipe() {
		ApiClient.Response response = importLink(at("/jsonld-graph.html"));
		assertThat(response.status()).as(response.body()).isEqualTo(201);
		JsonNode draft = response.json();
		assertThat(draft.get("kind").asString()).isEqualTo("link");
		assertThat(draft.get("sourceUrl").asString()).isEqualTo(at("/jsonld-graph.html"));
		JsonNode recipe = draft.get("recipe");
		assertThat(recipe.get("title").asString()).isEqualTo("Smoky bean chilli & rice");
		assertThat(recipe.get("servings").asInt()).isEqualTo(4);
		assertThat(recipe.get("prepMinutes").asInt()).isEqualTo(15);
		assertThat(recipe.get("cookMinutes").asInt()).isEqualTo(65);
		assertThat(recipe.get("sourceUrl").asString()).isEqualTo(at("/jsonld-graph.html"));
		assertThat(recipe.get("ingredients")).hasSize(7);
		assertThat(recipe.at("/ingredients/3/text").asString()).isEqualTo("2 x 400g tins kidney beans, drained");
		assertThat(recipe.at("/ingredients/3/needsCheck").asBoolean()).isFalse();
		assertThat(recipe.get("steps")).hasSize(4);

		String id = draft.get("id").asString();
		assertThat(cook.get("/api/imports/" + id).json()).isEqualTo(draft);
		assertThat(jdbc.queryForObject("select count(*) from recipe r join household_member m on m.household_id = r.household_id "
				+ "join import_draft d on d.household_id = m.household_id where d.id = ?::uuid", Integer.class, id))
			.as("nothing joins the collection before Save").isZero();

		Map<String, Object> checked = Map.of("title", "Smoky bean chilli", "servings", 4,
				"sourceUrl", recipe.get("sourceUrl").asString(),
				"ingredients", List.of("2 tbsp olive oil", "1 onion, finely chopped"),
				"steps", List.of("Fry the onion.", "Simmer."));
		ApiClient.Response saved = cook.post("/api/imports/" + id + "/save", json(checked));
		assertThat(saved.status()).as(saved.body()).isEqualTo(201);
		assertThat(saved.json().get("title").asString()).isEqualTo("Smoky bean chilli");
		assertThat(saved.json().get("sourceUrl").asString()).isEqualTo(at("/jsonld-graph.html"));
		assertThat(cook.get("/api/imports/" + id).status()).as("the draft goes on save").isEqualTo(404);
		assertThat(cook.get("/api/recipes/" + saved.json().get("id").asString()).status()).isEqualTo(200);
	}

	@Test
	void thePagesPictureIsKeptAsTheRecipesCoverUntilThereIsADishPhoto() {
		JsonNode draft = importLink(at("/with-picture.html")).json();
		assertThat(draft.get("photo").isNull()).as("the check screen shows no page photo for a link").isTrue();
		String id = draft.get("id").asString();
		assertThat(cook.get("/api/imports/" + id + "/photo").status()).isEqualTo(404);

		ApiClient.Response saved = cook.post("/api/imports/" + id + "/save",
				json(Map.of("title", "Pea risotto", "ingredients", List.of("300g risotto rice"))));
		assertThat(saved.status()).as(saved.body()).isEqualTo(201);
		JsonNode recipe = saved.json();
		String cover = recipe.get("coverPhotoId").asString();
		assertThat(recipe.get("coverPicked").asBoolean()).isFalse();
		assertThat(recipe.get("sourcePhotoId").isNull()).as("it isn't a photo of the page").isTrue();
		assertThat(jdbc.queryForObject("select kind from photo where id = ?::uuid", String.class, cover)).isEqualTo("web");
		assertThat(jdbc.queryForObject("select width from photo where id = ?::uuid", Integer.class, cover)).isEqualTo(800);
		assertThat(cook.getBytes("/api/photos/" + cover + "?size=small").statusCode()).isEqualTo(200);
		assertThat(cook.get("/api/recipes").json().get(0).get("coverPhotoId").asString()).isEqualTo(cover);

		String recipeId = recipe.get("id").asString();
		String cookId = cook.post("/api/recipes/" + recipeId + "/cooks", "").json().get("id").asString();
		String dish = cook.upload("/api/cooks/" + cookId + "/photos", "file", "IMG_0042.jpg", "image/jpeg",
				TestPhotos.phoneJpeg(100, 100, 1)).json().get("id").asString();
		assertThat(cook.get("/api/recipes/" + recipeId).json().get("coverPhotoId").asString()).isEqualTo(dish);
	}

	@Test
	void aMissingOrPrivatePictureStillImportsTheRecipe() {
		for (String page : List.of("/missing-picture.html", "/private-picture.html")) {
			ApiClient.Response response = importLink(at(page));
			assertThat(response.status()).as(page + ": " + response.body()).isEqualTo(201);
			String id = response.json().get("id").asString();
			assertThat(jdbc.queryForObject("select photo_id is null from import_draft where id = ?::uuid", Boolean.class, id))
				.as(page).isTrue();
			JsonNode saved = cook.post("/api/imports/" + id + "/save",
					json(Map.of("title", "Pea risotto", "ingredients", List.of("300g risotto rice")))).json();
			assertThat(saved.get("coverPhotoId").isNull()).as(page).isTrue();
		}
	}

	@Test
	void discardingALinkDraftDeletesItsPicture() {
		String id = importLink(at("/with-picture.html")).json().get("id").asString();
		String key = jdbc.queryForObject("select photo_key from import_draft where id = ?::uuid", String.class, id);
		assertThat(key).isNotNull();
		Path large = Path.of(photoFolder, key + "-large.jpg");
		assertThat(Files.exists(large)).isTrue();
		assertThat(cook.delete("/api/imports/" + id).status()).isEqualTo(204);
		assertThat(Files.exists(large)).isFalse();
	}

	@Test
	void aPageWithMicrodataFillsADraft() {
		JsonNode recipe = importLink(at("/microdata.html")).json().get("recipe");
		assertThat(recipe.get("title").asString()).isEqualTo("Leek and potato soup");
		assertThat(recipe.get("servings").asInt()).isEqualTo(6);
		assertThat(recipe.get("ingredients")).hasSize(5);
		assertThat(recipe.get("steps")).hasSize(3);
	}

	@Test
	void aPageWithoutRecipeDataOffersPasting() {
		ApiClient.Response response = importLink(at("/no-recipe.html"));
		assertThat(response.status()).isEqualTo(422);
		assertThat(response.contentType()).startsWith("application/problem+json");
		assertThat(response.json().get("pasteInstead").asBoolean()).isTrue();
		assertThat(response.json().get("detail").asString()).startsWith("We couldn’t read a recipe on that page.");
	}

	@Test
	void refusesPrivateAddressesUnsafeRedirectsAndOversizedPages() {
		for (String url : List.of("http://10.0.0.1/recipe", "http://169.254.169.254/latest/meta-data/",
				"http://[::1]:" + port + "/api/me", at("/to-metadata"))) {
			ApiClient.Response response = importLink(url);
			assertThat(response.status()).as(url).isEqualTo(400);
			assertThat(response.json().at("/errors/url").asString()).as(url).contains("private or local address");
		}
		ApiClient.Response huge = importLink(at("/huge"));
		assertThat(huge.status()).isEqualTo(422);
		assertThat(huge.json().get("detail").asString()).contains("too big");
		assertThat(huge.json().get("pasteInstead").asBoolean()).isTrue();

		for (String url : List.of("example.com/recipe", "file:///etc/passwd", "javascript:alert(1)")) {
			ApiClient.Response response = importLink(url);
			assertThat(response.status()).as(url).isEqualTo(400);
			assertThat(response.json().at("/errors/url").asString()).as(url).contains("https://");
		}
	}

	@Test
	void pastedTextIsSortedIntoADraftWithLinesToCheck() {
		String text = "Eggy bread\nServes 2\n\nIngredients\n2 eggs\n200g\n2 slices bread\n\nMethod\n1. Beat the eggs.\n2. Soak and fry.";
		ApiClient.Response response = cook.post("/api/imports/text", json(Map.of("text", text)));
		assertThat(response.status()).as(response.body()).isEqualTo(201);
		JsonNode draft = response.json();
		assertThat(draft.get("kind").asString()).isEqualTo("text");
		assertThat(draft.get("sourceText").asString()).isEqualTo(text);
		JsonNode recipe = draft.get("recipe");
		assertThat(recipe.get("title").asString()).isEqualTo("Eggy bread");
		assertThat(recipe.get("servings").asInt()).isEqualTo(2);
		assertThat(recipe.get("ingredients").valueStream().map(l -> l.get("text").asString() + ":" + l.get("needsCheck").asBoolean()))
			.containsExactly("2 eggs:false", "200g:true", "2 slices bread:false");
		assertThat(recipe.get("steps").valueStream().map(JsonNode::asString)).containsExactly("Beat the eggs.", "Soak and fry.");

		assertThat(cook.post("/api/imports/text", json(Map.of("text", "  "))).json().at("/errors/text").asString())
			.isEqualTo("Paste the recipe’s text.");
	}

	@Test
	void draftsBelongToOneHouseholdAndCanBeDiscarded() {
		String id = cook.post("/api/imports/text", json(Map.of("text", "Toast\n2 slices bread"))).json().get("id").asString();
		ApiClient other = ApiClient.newAccount(port);
		assertThat(other.get("/api/imports/" + id).status()).isEqualTo(404);
		assertThat(other.delete("/api/imports/" + id).status()).isEqualTo(404);
		assertThat(other.post("/api/imports/" + id + "/save", json(Map.of("title", "Mine"))).status()).isEqualTo(404);

		assertThat(cook.delete("/api/imports/" + id).status()).isEqualTo(204);
		assertThat(cook.get("/api/imports/" + id).status()).isEqualTo(404);
	}

	@Test
	void draftsGoAfterSevenDays() {
		String id = cook.post("/api/imports/text", json(Map.of("text", "Toast\n2 slices bread"))).json().get("id").asString();
		jdbc.update("update import_draft set created_at = ? where id = ?::uuid",
				Timestamp.from(Instant.now().minus(Duration.ofDays(7)).minusSeconds(60)), id);
		assertThat(cook.get("/api/imports/" + id).status()).isEqualTo(404);
		imports.deleteOldDrafts();
		assertThat(jdbc.queryForObject("select count(*) from import_draft where id = ?::uuid", Integer.class, id)).isZero();
	}

	@Test
	void limitsLinkImportsPerHousehold() {
		for (int i = 0; i < 30; i++) {
			assertThat(importLink(at("/no-recipe.html")).status()).isEqualTo(422);
		}
		ApiClient.Response limited = importLink(at("/no-recipe.html"));
		assertThat(limited.status()).isEqualTo(429);
		assertThat(limited.raw().headers().firstValue("Retry-After")).isPresent();
		assertThat(ApiClient.newAccount(port).post("/api/imports/link", json(Map.of("url", at("/no-recipe.html")))).status())
			.as("another household has its own allowance").isEqualTo(422);
	}
}
