package uk.recipes.importing;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request and response bodies for /api/imports. */
final class ImportApi {

	private ImportApi() {
	}

	record LinkRequest(
			@NotBlank(message = "Paste a link to the recipe.") @Size(max = 2000, message = "That link is too long.") String url) {
	}

	record TextRequest(
			@NotBlank(message = "Paste the recipe’s text.") @Size(max = 50_000, message = "That’s too much text. Paste one recipe at a time.") String text) {
	}

	record DraftLine(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String text,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Show “Check this one”: the line couldn’t be read") boolean needsCheck) {
	}

	/** The recipe as read, for the user to check. Only what was found is filled in. */
	record DraftRecipe(
			String title,
			String description,
			Integer servings,
			Integer prepMinutes,
			Integer cookMinutes,
			String sourceUrl,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<DraftLine> ingredients,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> steps) {
	}

	record ImportView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = { "link", "text", "photo" }) String kind,
			@Schema(description = "The page it was read from, after redirects") String sourceUrl,
			@Schema(description = "The text that was pasted") String sourceText,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) DraftRecipe recipe) {
	}
}
