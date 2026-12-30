package uk.recipes.recipe;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import uk.recipes.cooking.CookApi.CookView;
import uk.recipes.cooking.CookApi.NextTimeNote;

/** Request and response bodies for /api/recipes. */
public final class RecipeApi {

	private RecipeApi() {
	}

	/**
	 * A recipe as typed. Ingredients are lines exactly as typed, one per entry; a line ending in a colon,
	 * such as "For the sauce:", starts a section. Steps are one per entry. Only the title is required.
	 */
	public record RecipeRequest(
			@NotBlank(message = "Add a name.") @Size(max = 200, message = "Use up to 200 characters.") String title,
			@Size(max = 4000, message = "Use up to 4,000 characters.") String description,
			@Size(max = 2000, message = "That link is too long.") String sourceUrl,
			@Min(value = 1, message = "Use a number from 1 to 100.") @Max(value = 100, message = "Use a number from 1 to 100.") Integer servings,
			@Min(value = 0, message = "Use a number of minutes.") @Max(value = 2880, message = "Use up to 2,880 minutes.") Integer prepMinutes,
			@Min(value = 0, message = "Use a number of minutes.") @Max(value = 2880, message = "Use up to 2,880 minutes.") Integer cookMinutes,
			@Size(max = 300, message = "Use up to 300 lines.") List<@Size(max = 500, message = "Keep each line under 500 characters.") String> ingredients,
			@Size(max = 100, message = "Use up to 100 steps.") List<@Size(max = 4000, message = "Keep each step under 4,000 characters.") String> steps,
			@Size(max = 20, message = "Use up to 20 tags.") List<@Size(max = 40, message = "Keep each tag under 40 characters.") String> tags,
			@Schema(description = "Required when updating: the version you edited. A stale one gets 409.") Long version) {

		List<String> ingredientLines() {
			return ingredients == null ? List.of() : ingredients;
		}

		List<String> stepLines() {
			return steps == null ? List.of() : steps;
		}

		List<String> tagNames() {
			return tags == null ? List.of() : tags;
		}
	}

	public record IngredientLine(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(description = "The heading this line sits under, e.g. \"For the sauce\"") String section,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The line exactly as typed") String text,
			@Schema(description = "The ingredient as written in this line, e.g. \"chicken thighs\"") String name,
			Double quantity,
			Double quantityMax,
			String unit,
			String preparation,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean optional,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The line couldn't be read; show it as typed and don't scale it") boolean needsCheck,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "With a swap: everything the swap uses is in the cupboard") boolean inCupboard,
			@Schema(description = "The ingredient it was read as, for ingredient help. Empty if it couldn't be read") UUID ingredientId,
			@Schema(description = "The shop the list would put it under: pinned, or learned from purchases") String shopName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The built-in guide covers it, so it shows “Find or swap”") boolean inGuide,
			@Schema(description = "The swap chosen for the next cook, if any") LineSwap swap) {
	}

	@Schema(description = "“Use this instead” for the next cook. The saved recipe is unchanged")
	public record LineSwap(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID substitutionId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
	}

	public record RecipeView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
			String description,
			String sourceUrl,
			Integer servings,
			Integer prepMinutes,
			Integer cookMinutes,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> tags,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<IngredientLine> ingredients,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> steps,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "How many times it has been cooked") int timesMade,
			LocalDate lastMadeOn,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The cooking log, newest first") List<CookView> cooks,
			@Schema(description = "The newest note for next time") NextTimeNote nextTime,
			@Schema(description = "The picked cover, else the newest dish photo, else the photo it was imported with") UUID coverPhotoId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The cover was picked, rather than being the newest photo") boolean coverPicked,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Lines one tap would add: not optional and not in the cupboard") int toBuy,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Some of it is on the shopping list") boolean onList,
			@Schema(description = "The photo of the page it was read from, served at /api/photos/{id}") UUID sourcePhotoId) {
	}

	/** Picks the cover. Null goes back to showing the newest dish photo. */
	public record CoverRequest(UUID photoId) {
	}

	public record RecipeSummary(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
			Integer prepMinutes,
			Integer cookMinutes,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<String> tags,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Ingredients to buy: lines that aren't optional and aren't in the cupboard. A line that couldn't be read counts") int toBuy,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int timesMade,
			LocalDate lastMadeOn,
			@Schema(description = "The picked cover, else the newest dish photo, else the photo it was imported with") UUID coverPhotoId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Some of it is on the shopping list") boolean onList) {
	}

	enum Show {
		ALL, MADE, NOT_MADE, FEW_TO_BUY
	}
}
