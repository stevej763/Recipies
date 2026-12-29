package uk.recipes.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import uk.recipes.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SpaConfigTests {

	@Autowired
	MockMvcTester mvc;

	@Test
	void appRoutesGetTheReactAppWithoutSigningIn() {
		assertThat(mvc.get().uri("/list")).hasStatusOk().bodyText().contains("test app");
		assertThat(mvc.get().uri("/recipes/3f2a")).hasStatusOk().bodyText().contains("test app");
		assertThat(mvc.get().uri("/signin")).hasStatusOk().bodyText().contains("test app");
	}

	@Test
	void realFilesAreServed() {
		assertThat(mvc.get().uri("/app.js")).hasStatusOk().bodyText().contains("console.log");
	}

	@Test
	void apiPathsAreNeverTheApp() {
		assertThat(mvc.get().uri("/api/nothing-here")).hasStatus4xxClientError().bodyText().doesNotContain("test app");
		assertThat(mvc.get().uri("/api")).hasStatus4xxClientError().bodyText().doesNotContain("test app");
	}

	@Test
	void missingFilesAreNotFound() {
		assertThat(mvc.get().uri("/assets/missing.js")).hasStatus(404);
	}
}
