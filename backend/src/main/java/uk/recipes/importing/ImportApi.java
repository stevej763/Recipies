package uk.recipes.importing;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import uk.recipes.photo.PhotoView;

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

	/** A box drawn on the photo, in fractions of its width and height, from the top left. */
	record BoxRequest(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @DecimalMin("0") @DecimalMax("1") Double x,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @DecimalMin("0") @DecimalMax("1") Double y,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @DecimalMin("0.01") @DecimalMax("1") Double width,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @DecimalMin("0.01") @DecimalMax("1") Double height) {
	}

	/** No boxes reads the whole photo. The method box needs an ingredients box. */
	record ReadRequest(@Valid BoxRequest ingredients, @Valid BoxRequest method) {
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
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> steps,
			@Schema(description = "From a photo: no ingredient lines were found, or at least half are doubtful, so typing is offered") Boolean readBadly) {
	}

	record ImportView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = { "link", "text", "photo" }) String kind,
			@Schema(description = "The page it was read from, after redirects") String sourceUrl,
			@Schema(description = "The text that was pasted") String sourceText,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) DraftRecipe recipe,
			@Schema(description = "A photo draft's photo, served at /api/imports/{id}/photo") PhotoView photo,
			@Schema(description = "A photo draft has been read") Boolean read) {
	}
}
