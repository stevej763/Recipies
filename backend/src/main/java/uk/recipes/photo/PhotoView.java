package uk.recipes.photo;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A photo, served at /api/photos/{id}. Width and height are of the large size. */
public record PhotoView(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int width,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int height) {
}
