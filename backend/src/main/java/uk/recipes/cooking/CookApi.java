package uk.recipes.cooking;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import uk.recipes.photo.PhotoView;

/** Request and response bodies for the cooking log. */
public final class CookApi {

	private CookApi() {
	}

	public record CookRequest(
			@Schema(description = "The day it was made, on the cook's own calendar. Today in the UK if left out") LocalDate cookedOn,
			@Schema(description = "Portions made") @Min(value = 1, message = "Use a number from 1 to 100.") @Max(value = 100, message = "Use a number from 1 to 100.") Integer servings) {
	}

	/** Replaces all three. Send null to clear "make it again" or the note. */
	public record CookUpdate(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull(message = "Choose a date.") LocalDate cookedOn,
			@Schema(allowableValues = { "not_again", "good", "favourite" }) @Pattern(regexp = "not_again|good|favourite", message = "Choose Not again, Good or Favourite.") String makeAgain,
			@Size(max = 2000, message = "Use up to 2,000 characters.") String nextTimeNote) {
	}

	public record CookView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate cookedOn,
			Integer servings,
			@Schema(allowableValues = { "not_again", "good", "favourite" }) String makeAgain,
			String nextTimeNote,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Newest first") List<PhotoView> photos,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Swaps used this time, to say afterwards whether they worked") List<UsedSwap> swaps) {
	}

	public record UsedSwap(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID substitutionId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The recipe's own ingredient it replaced") String insteadOf,
			@Schema(description = "True if marked as worked, false if not, empty if not said") Boolean worked) {
	}

	/** The newest note from the cooking log, shown at the top of the recipe and in cook mode. */
	public record NextTimeNote(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String note,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate cookedOn) {
	}
}
