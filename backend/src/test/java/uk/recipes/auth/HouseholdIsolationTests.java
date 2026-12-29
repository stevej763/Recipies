package uk.recipes.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import uk.recipes.TestcontainersConfiguration;
import uk.recipes.web.ProblemException;

/**
 * There is no household data to fetch yet, so a test-only endpoint stands in for one, written the way
 * the real ones will be: the household comes from the session, and anything outside it is a 404.
 * Milestone 3 repeats this check with recipes.
 */
@Import({ TestcontainersConfiguration.class, HouseholdIsolationTests.HouseholdEndpoint.class })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class HouseholdIsolationTests {

	@TestConfiguration
	@RestController
	static class HouseholdEndpoint {

		@Autowired
		JdbcTemplate jdbc;

		@GetMapping("/api/test/households/{id}")
		Map<String, Object> household(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
			return jdbc.queryForList("select name from household where id = ? and id = ?", id, user.householdId())
				.stream().findFirst().orElseThrow(ProblemException::notFound);
		}
	}

	@LocalServerPort
	int port;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void aSecondUserGets404ForTheFirstUsersData() {
		String first = "first-" + UUID.randomUUID() + "@example.com";
		ApiClient firstBrowser = new ApiClient(port);
		firstBrowser.signUp(first, AuthApiTests.PASSWORD);
		UUID firstHousehold = jdbc.queryForObject("""
				select m.household_id from household_member m join app_user u on u.id = m.user_id
				where u.email = ?""", UUID.class, first);

		assertThat(firstBrowser.get("/api/test/households/" + firstHousehold).status()).isEqualTo(200);

		ApiClient secondBrowser = new ApiClient(port);
		secondBrowser.signUp("second-" + UUID.randomUUID() + "@example.com", AuthApiTests.PASSWORD);
		var response = secondBrowser.get("/api/test/households/" + firstHousehold);
		assertThat(response.status()).isEqualTo(404);
		assertThat(response.contentType()).startsWith("application/problem+json");
	}
}
