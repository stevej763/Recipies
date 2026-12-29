package uk.recipes.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@WebMvcTest
@Import(SpaConfig.class)
class SpaConfigTests {

	@Autowired
	MockMvcTester mvc;

	@Test
	void appRoutesGetTheReactApp() {
		assertThat(mvc.get().uri("/list")).hasStatusOk().bodyText().contains("test app");
		assertThat(mvc.get().uri("/recipes/3f2a")).hasStatusOk().bodyText().contains("test app");
	}

	@Test
	void realFilesAreServed() {
		assertThat(mvc.get().uri("/app.js")).hasStatusOk().bodyText().contains("console.log");
	}

	@Test
	void apiAndMissingFilesAreNotFound() {
		assertThat(mvc.get().uri("/api/nothing-here")).hasStatus(404);
		assertThat(mvc.get().uri("/api")).hasStatus(404);
		assertThat(mvc.get().uri("/assets/missing.js")).hasStatus(404);
	}
}
