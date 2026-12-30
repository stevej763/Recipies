package uk.recipes.ingredient;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Request and response bodies for the ingredient help panel, swaps and "Same as another ingredient". */
public final class HelpApi {

	private HelpApi() {
	}

	@Schema(description = "The shop the list puts it under, and why, such as “Lidl, 3 of your last 4 times”")
	public record SuggestionView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID shopId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String shopName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean pinned,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String reason) {
	}

	@Schema(description = "You bought it here")
	public record BoughtView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID shopId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String shopName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int times,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate lastOn) {
	}

	@Schema(description = "Commonly stocked here, from the built-in guide. Never live stock")
	public record StockedView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String shopName, String where) {
	}

	@Schema(description = "The shop's own search page for it, which shows live stock")
	public record LinkView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String shopName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String url) {
	}

	public record SwapView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The ratio, such as “Use half as much”") String how,
			@Schema(description = "What changes, such as “less smoky”") String effect,
			@Schema(description = "A common allergen it may add. Never a promise that it is safe") String allergen,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = { "built_in", "ai", "user" }) String origin,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Everything it uses is in the cupboard") boolean inCupboard,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "What it uses that isn't in the cupboard") List<String> needs,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Marked as worked. Swaps marked as not working aren't sent") boolean worked,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Chosen for the next cook of the recipe asked about") boolean active) {
	}

	@Schema(description = "A place AI found on the web. Always shown as “AI suggestion, not checked”")
	public record AiPlaceView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name, String where,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The page it was found on") String url) {
	}

	@Schema(description = "A page the web search returned")
	public record SourceView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String url) {
	}

	@Schema(description = "Places to buy it that AI found on the web, with every page the search returned")
	public record AiPlacesView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<AiPlaceView> places,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<SourceView> sources,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate askedOn) {
	}

	public record HelpView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID ingredientId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Built in, so it can't be merged into another") boolean builtIn,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The built-in guide covers it") boolean inGuide,
			@Schema(description = "What it is, from the guide") String description,
			@Schema(description = "The likely aisle, from the guide") String aisle,
			@Schema(description = "When a person last checked the guide entry. Empty for a draft") LocalDate reviewedOn,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean inCupboard,
			SuggestionView suggestion,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Most recent first") List<BoughtView> bought,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<StockedView> stocked,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<LinkView> links,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Ranked: worked, in the cupboard, built in, AI") List<SwapView> swaps,
			@Schema(description = "When AI was last asked for swaps, if within 90 days. Asking again reuses that answer") LocalDate ideasAskedOn,
			@Schema(description = "What AI found on the web, if asked within 90 days") AiPlacesView aiPlaces) {
	}

	public record IngredientMatch(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean builtIn) {
	}

	public record MergeRequest(@NotNull(message = "Choose the ingredient to keep.") UUID keepId) {
	}

	public record VerdictRequest(@Schema(description = "True: it worked. False: it didn't, and it is hidden. Empty: forget") Boolean worked) {
	}

	public record SwapRequest(@NotNull(message = "Choose a swap.") UUID substitutionId) {
	}
}
