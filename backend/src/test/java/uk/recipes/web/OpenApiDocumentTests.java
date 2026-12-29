package uk.recipes.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import uk.recipes.TestcontainersConfiguration;

/**
 * Keeps frontend/src/api/openapi.json, which the frontend's types are generated from, in step with the API.
 * If this fails, run {@code ./mvnw test -Dtest=OpenApiDocumentTests -Dopenapi.write=true}, then
 * {@code npm run api:types} in frontend/.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiDocumentTests {

	static final Path DOCUMENT = Path.of("../frontend/src/api/openapi.json");

	@Autowired
	MockMvcTester mvc;

	@Test
	void committedDocumentMatchesTheApi() throws IOException {
		String served = mvc.get().uri("/api/openapi.json").exchange().getResponse().getContentAsString();
		JsonMapper json = JsonMapper.builder()
			.enable(SerializationFeature.INDENT_OUTPUT)
			.enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
			.build();
		String pretty = json.writeValueAsString(json.readValue(served, java.util.Map.class)) + "\n";

		if (Boolean.getBoolean("openapi.write") || !Files.exists(DOCUMENT)) {
			Files.createDirectories(DOCUMENT.getParent());
			Files.writeString(DOCUMENT, pretty);
		}
		assertThat(Files.readString(DOCUMENT))
			.as("frontend/src/api/openapi.json is out of date; see this test's comment")
			.isEqualTo(pretty);
	}
}
