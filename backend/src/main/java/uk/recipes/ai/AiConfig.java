package uk.recipes.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Claude when ANTHROPIC_API_KEY is set, the fake when RECIPES_AI_FAKE is true, and otherwise a service that
 * is off, which hides every AI button and photo reading.
 */
@Configuration(proxyBeanMethods = false)
class AiConfig {

	private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

	@Bean
	IdeasService ideasService(@Value("${recipes.ai.api-key:}") String apiKey,
			@Value("${recipes.ai.fake:false}") boolean fake,
			@Value("${recipes.ai.ideas-model:claude-opus-5-6}") String ideasModel,
			@Value("${recipes.ai.photo-model:claude-sonnet-5-6}") String photoModel) {
		if (fake) {
			log.warn("AI is the fake: ideas and photo readings are made up");
			return new FakeIdeasService();
		}
		if (apiKey.isBlank()) {
			log.info("No ANTHROPIC_API_KEY: AI ideas and photo reading are off");
			return new OffIdeasService();
		}
		log.info("AI is on: {} for ideas, {} for photos", ideasModel, photoModel);
		return new ClaudeIdeasService(apiKey.strip(), ideasModel, photoModel);
	}
}
