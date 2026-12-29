package uk.recipes.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import uk.recipes.ApiClient;
import uk.recipes.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AuthApiTests {

	static final String PASSWORD = "correct horse battery";

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	ApiClient browser;

	@BeforeEach
	void newBrowser() {
		browser = new ApiClient(port);
	}

	static String newEmail() {
		return "cook-" + UUID.randomUUID() + "@example.com";
	}

	@Test
	void anyoneCanSignUpAndIsSignedIn() {
		String email = newEmail();
		var signUp = browser.post("/api/auth/signup",
				"{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\",\"displayName\":\" Steve \"}");
		assertThat(signUp.status()).isEqualTo(201);
		assertThat(signUp.json().get("email").asString()).isEqualTo(email);
		assertThat(signUp.json().get("displayName").asString()).isEqualTo("Steve");

		var me = browser.get("/api/me");
		assertThat(me.status()).isEqualTo(200);
		assertThat(me.json().get("email").asString()).isEqualTo(email);
	}

	@Test
	void signUpCreatesAHouseholdAndStoresNoPlainPassword() {
		String email = newEmail();
		browser.signUp(email, PASSWORD);
		var row = jdbc.queryForMap("""
				select u.password_hash, h.name, m.role from app_user u
				join household_member m on m.user_id = u.id join household h on h.id = m.household_id
				where u.email = ?""", email);
		assertThat(row.get("role")).isEqualTo("owner");
		assertThat(row.get("name")).isEqualTo("Home");
		assertThat((String) row.get("password_hash")).startsWith("{bcrypt}").doesNotContain(PASSWORD);
	}

	@Test
	void anEmailCanOnlyHaveOneAccountWhateverItsCase() {
		String email = newEmail();
		browser.signUp(email, PASSWORD);
		var again = new ApiClient(port).signUp(email.toUpperCase(), PASSWORD);
		assertThat(again.status()).isEqualTo(400);
		assertThat(again.json().at("/errors/email").asString()).isEqualTo(AccountService.EMAIL_TAKEN);
	}

	@Test
	void badSignUpsGetFieldErrorsAsProblemJson() {
		var bad = browser.signUp("not-an-email", "short");
		assertThat(bad.status()).isEqualTo(400);
		assertThat(bad.contentType()).startsWith("application/problem+json");
		assertThat(bad.json().at("/errors/email").asString()).contains("like name@example.com");

		var shortPassword = browser.signUp(newEmail(), "short");
		assertThat(shortPassword.status()).isEqualTo(400);
		assertThat(shortPassword.json().at("/errors/password").asString()).isEqualTo("Use at least 12 characters.");

		var tooLong = browser.signUp(newEmail(), "a".repeat(73));
		assertThat(tooLong.json().at("/errors/password").asString()).contains("too long");
	}

	@Test
	void signOutThenSignInAgain() {
		String email = newEmail();
		browser.signUp(email, PASSWORD);

		assertThat(browser.post("/api/auth/logout", null).status()).isEqualTo(204);
		var me = browser.get("/api/me");
		assertThat(me.status()).isEqualTo(401);
		assertThat(me.contentType()).startsWith("application/problem+json");

		assertThat(browser.signIn(email.toUpperCase(), PASSWORD).status()).isEqualTo(200);
		assertThat(browser.get("/api/me").status()).isEqualTo(200);
	}

	@Test
	void aWrongPasswordIsRefusedWithoutSayingWhichPartWasWrong() {
		String email = newEmail();
		new ApiClient(port).signUp(email, PASSWORD);

		var wrongPassword = browser.signIn(email, "not the password");
		var noSuchUser = browser.signIn(newEmail(), PASSWORD);
		for (var response : new ApiClient.Response[] { wrongPassword, noSuchUser }) {
			assertThat(response.status()).isEqualTo(401);
			assertThat(response.json().get("detail").asString()).isEqualTo(AuthController.WRONG_SIGN_IN);
		}
		assertThat(browser.get("/api/me").status()).isEqualTo(401);
	}

	@Test
	void repeatedWrongPasswordsAreSlowedDown() {
		String email = newEmail();
		new ApiClient(port).signUp(email, PASSWORD);
		for (int i = 0; i < 5; i++) {
			assertThat(browser.signIn(email, "wrong password " + i).status()).isEqualTo(401);
		}
		var blocked = browser.signIn(email, PASSWORD);
		assertThat(blocked.status()).isEqualTo(429);
		assertThat(blocked.raw().headers().firstValue("Retry-After")).isPresent();
	}

	@Test
	void changesWithoutTheCsrfTokenAreRefused() {
		browser.sendCsrf = false;
		assertThat(browser.signUp(newEmail(), PASSWORD).status()).isEqualTo(403);
		assertThat(browser.signIn(newEmail(), PASSWORD).status()).isEqualTo(403);
	}

	@Test
	void theApiNeedsASignedInUser() {
		assertThat(browser.get("/api/me").status()).isEqualTo(401);
		assertThat(browser.get("/api/anything").status()).isEqualTo(401);
		assertThat(browser.get("/api/health").status()).isEqualTo(200);
	}

	@Test
	void changingThePasswordSignsOutOtherDevices() {
		String email = newEmail();
		browser.signUp(email, PASSWORD);
		ApiClient phone = new ApiClient(port);
		phone.signIn(email, PASSWORD);
		assertThat(phone.get("/api/me").status()).isEqualTo(200);

		var wrongCurrent = browser.put("/api/me/password",
				"{\"currentPassword\":\"not it at all\",\"newPassword\":\"a brand new password\"}");
		assertThat(wrongCurrent.status()).isEqualTo(400);
		assertThat(wrongCurrent.json().at("/errors/currentPassword").asString()).isEqualTo("That isn’t your current password.");

		var tooShort = browser.put("/api/me/password",
				"{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"short\"}");
		assertThat(tooShort.json().at("/errors/newPassword").asString()).isEqualTo("Use at least 12 characters.");

		var changed = browser.put("/api/me/password",
				"{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"a brand new password\"}");
		assertThat(changed.status()).isEqualTo(204);

		assertThat(browser.get("/api/me").status()).isEqualTo(200);
		assertThat(phone.get("/api/me").status()).isEqualTo(401);
		assertThat(new ApiClient(port).signIn(email, PASSWORD).status()).isEqualTo(401);
		assertThat(new ApiClient(port).signIn(email, "a brand new password").status()).isEqualTo(200);
	}

	@Test
	void theSessionStoresNoPasswordHash() {
		String email = newEmail();
		browser.signUp(email, PASSWORD);
		String hash = jdbc.queryForObject("select password_hash from app_user where email = ?", String.class, email);
		String bcryptPart = hash.substring(hash.lastIndexOf('$') + 1);
		var attributes = jdbc.queryForList("select attribute_bytes from spring_session_attributes", byte[].class);
		assertThat(attributes).isNotEmpty();
		assertThat(attributes).noneMatch(bytes -> new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1).contains(bcryptPart));
	}
}
