package uk.recipes.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import uk.recipes.ApiClient;
import uk.recipes.TestHome;
import uk.recipes.TestcontainersConfiguration;
import uk.recipes.web.AttemptLimiter;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SessionApiTests {

	static final String PIN = ApiClient.PIN;

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TestHome home;

	@Autowired
	@Qualifier("pinTotal")
	AttemptLimiter pinTotal;

	ApiClient browser;

	@BeforeEach
	void emptyHousehold() {
		home.reset();
		browser = new ApiClient(port);
	}

	private ApiClient.Response choose(ApiClient client, String pin) {
		return client.post("/api/session/pin", "{\"pin\":\"" + pin + "\"}");
	}

	private ApiClient.Response unlock(ApiClient client, String pin) {
		return client.post("/api/session/unlock", "{\"pin\":\"" + pin + "\"}");
	}

	private void assertSession(ApiClient client, boolean pinChosen, boolean unlocked) {
		var session = client.get("/api/session");
		assertThat(session.status()).isEqualTo(200);
		assertThat(session.json().get("pinChosen").asBoolean()).isEqualTo(pinChosen);
		assertThat(session.json().get("unlocked").asBoolean()).isEqualTo(unlocked);
	}

	@Test
	void theFirstVisitChoosesThePinAndIsUnlocked() {
		assertSession(browser, false, false);

		var chose = choose(browser, PIN);
		assertThat(chose.status()).isEqualTo(200);
		assertSession(browser, true, true);
		assertThat(browser.post("/api/shops", "{\"name\":\"Corner shop\"}").status()).isEqualTo(201);
	}

	@Test
	void thePinCanOnlyBeChosenOnce() {
		choose(browser, PIN);
		var again = choose(new ApiClient(port), "1111");
		assertThat(again.status()).isEqualTo(409);
		assertThat(again.json().get("detail").asString()).isEqualTo(PinService.ALREADY_CHOSEN);
		assertThat(unlock(new ApiClient(port), "1111").status()).isEqualTo(401);
	}

	@Test
	void thePinIsFourToEightNumbersAndStoredHashed() {
		for (String bad : new String[] { "123", "123456789", "12a4", "١٢٣٤" }) {
			var refused = choose(browser, bad);
			assertThat(refused.status()).as(bad).isEqualTo(400);
			assertThat(refused.json().at("/errors/pin").asString()).isEqualTo(PinService.RULE);
		}
		var blank = choose(browser, "");
		assertThat(blank.json().at("/errors/pin").asString()).isEqualTo("Enter the PIN.");

		assertThat(choose(browser, "12345678").status()).isEqualTo(200);
		String hash = jdbc.queryForObject("select pin_hash from household", String.class);
		assertThat(hash).startsWith("{bcrypt}").doesNotContain("12345678");
	}

	@Test
	void unlockingNeedsTheRightPin() {
		choose(new ApiClient(port), PIN);
		assertSession(browser, true, false);

		var wrong = unlock(browser, "0000");
		assertThat(wrong.status()).isEqualTo(401);
		assertThat(wrong.json().get("detail").asString()).isEqualTo(SessionController.WRONG_PIN);
		assertSession(browser, true, false);

		assertThat(unlock(browser, PIN).status()).isEqualTo(200);
		assertSession(browser, true, true);
	}

	@Test
	void unlockingBeforeAPinIsChosenSaysToChooseOne() {
		var early = unlock(browser, PIN);
		assertThat(early.status()).isEqualTo(409);
		assertThat(early.json().get("detail").asString()).isEqualTo(SessionController.CHOOSE_FIRST);
	}

	@Test
	void repeatedWrongPinsFromOneAddressAreSlowedDown() {
		choose(new ApiClient(port), PIN);
		for (int i = 0; i < 5; i++) {
			assertThat(unlock(browser, "000" + i).status()).isEqualTo(401);
		}
		var blocked = unlock(browser, PIN);
		assertThat(blocked.status()).isEqualTo(429);
		assertThat(blocked.raw().headers().firstValue("Retry-After")).isPresent();
	}

	@Test
	void wrongPinsFromEverywhereTogetherAreLimitedToo() {
		choose(new ApiClient(port), PIN);
		// Twenty wrong guesses from other addresses.
		for (int i = 0; i < 20; i++) {
			pinTotal.recordFailure(SessionController.EVERYONE);
		}
		assertThat(unlock(browser, PIN).status()).isEqualTo(429);
	}

	@Test
	void readingIsOpenButChangesNeedTheUnlockedSession() {
		ApiClient cook = ApiClient.unlocked(port);
		String recipeId = cook.post("/api/recipes", "{\"title\":\"Dal\",\"ingredients\":[\"1 onion\"],\"steps\":[\"Cook.\"]}")
			.json().get("id").asString();

		for (String path : new String[] { "/api/recipes", "/api/recipes/" + recipeId, "/api/list", "/api/cupboard",
				"/api/shops", "/api/ingredients", "/api/ai", "/api/session" }) {
			assertThat(browser.get(path).status()).as(path).isEqualTo(200);
		}

		var refused = browser.post("/api/recipes", "{\"title\":\"Soup\"}");
		assertThat(refused.status()).isEqualTo(401);
		assertThat(refused.contentType()).startsWith("application/problem+json");
		assertThat(refused.json().get("detail").asString()).isEqualTo(SecurityConfig.LOCKED);
		for (ApiClient.Response response : new ApiClient.Response[] {
				browser.put("/api/recipes/" + recipeId, "{\"title\":\"Not dal\"}"),
				browser.delete("/api/recipes/" + recipeId),
				browser.post("/api/recipes/" + recipeId + "/cooks", ""),
				browser.post("/api/list/items", "{\"text\":\"bread\"}"),
				browser.post("/api/list/changes", "{\"changes\":[]}"),
				browser.post("/api/cupboard", "{\"text\":\"rice\"}"),
				browser.post("/api/shops", "{\"name\":\"Corner shop\"}"),
				browser.post("/api/imports/text", "{\"text\":\"Dal\"}"),
				browser.post("/api/ingredients/parse", "{\"lines\":[\"1 onion\"]}"),
				browser.put("/api/session/pin", "{\"currentPin\":\"" + PIN + "\",\"newPin\":\"1357\"}") }) {
			assertThat(response.status()).isEqualTo(401);
		}
		assertThat(cook.get("/api/recipes/" + recipeId).json().get("title").asString()).isEqualTo("Dal");
	}

	@Test
	void changesWithoutTheCsrfTokenAreRefused() {
		browser.sendCsrf = false;
		assertThat(choose(browser, PIN).status()).isEqualTo(403);
		assertThat(unlock(browser, PIN).status()).isEqualTo(403);
	}

	@Test
	void lockingEndsTheUnlock() {
		ApiClient cook = ApiClient.unlocked(port);
		assertThat(cook.post("/api/session/lock", null).status()).isEqualTo(204);
		assertSession(cook, true, false);
		assertThat(cook.post("/api/shops", "{\"name\":\"Corner shop\"}").status()).isEqualTo(401);
		assertThat(unlock(cook, PIN).status()).isEqualTo(200);
		assertSession(cook, true, true);
	}

	@Test
	void changingThePinLocksOtherDevices() {
		ApiClient cook = ApiClient.unlocked(port);
		ApiClient phone = ApiClient.unlocked(port);

		var wrongCurrent = cook.put("/api/session/pin", "{\"currentPin\":\"0000\",\"newPin\":\"1357\"}");
		assertThat(wrongCurrent.status()).isEqualTo(400);
		assertThat(wrongCurrent.json().at("/errors/currentPin").asString()).isEqualTo(SessionController.WRONG_CURRENT_PIN);

		var tooShort = cook.put("/api/session/pin", "{\"currentPin\":\"" + PIN + "\",\"newPin\":\"13\"}");
		assertThat(tooShort.json().at("/errors/newPin").asString()).isEqualTo(PinService.RULE);

		var changed = cook.put("/api/session/pin", "{\"currentPin\":\"" + PIN + "\",\"newPin\":\"1357\"}");
		assertThat(changed.status()).isEqualTo(204);

		assertSession(cook, true, true);
		assertSession(phone, true, false);
		assertThat(unlock(new ApiClient(port), PIN).status()).isEqualTo(401);
		assertThat(unlock(new ApiClient(port), "1357").status()).isEqualTo(200);
	}

	@Test
	void theSessionStoresNoPinHash() {
		ApiClient.unlocked(port);
		String hash = jdbc.queryForObject("select pin_hash from household", String.class);
		String bcryptPart = hash.substring(hash.lastIndexOf('$') + 1);
		var attributes = jdbc.queryForList("select attribute_bytes from spring_session_attributes", byte[].class);
		assertThat(attributes).isNotEmpty();
		assertThat(attributes).noneMatch(bytes -> new String(bytes, StandardCharsets.ISO_8859_1).contains(bcryptPart));
	}

	@Test
	void healthNeedsNothing() {
		assertThat(browser.get("/api/health").status()).isEqualTo(200);
	}
}
