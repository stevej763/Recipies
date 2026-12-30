package uk.recipes.shopping;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies for /api/list, /api/shops and /api/cupboard. */
public final class ShoppingApi {

	private ShoppingApi() {
	}

	public record ShopView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {
	}

	public record ShopRequest(@Size(max = 60, message = "Use up to 60 characters.") String name) {
	}

	public record ShopMove(@NotNull(message = "Say where it goes.") @Min(0) @Max(100) Integer position) {
	}

	@Schema(description = "An amount on the list, added up. Quantity is a plain number; the app rounds it for showing")
	public record AmountView(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) double quantity, String unit) {
	}

	public record ItemView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			UUID ingredientId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Totals that can't be added together, such as 1 and 100 g, in the order they were added. Empty for “some”") List<AmountView> amounts,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Titles of the recipes it is for. Empty when it was added by hand") List<String> forRecipes,
			UUID shopId,
			String shopName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean checked,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Ticked, and the shop it was bought at is known. Finish shop asks about ticks without one") boolean recorded,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Finish shop puts it in the cupboard") boolean keeps,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) long version,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "With no shop yet: up to two chains the guide says commonly stock it, yours first") List<String> tryAt) {
	}

	public record BatchView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID recipeId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
			Integer servings) {
	}

	public record ListView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Oldest first") List<ItemView> items,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Each time a recipe was added, oldest first") List<BatchView> batches) {
	}

	public record PreviewRequest(
			@NotNull(message = "Choose a recipe.") UUID recipeId,
			@Min(value = 1, message = "Use a number from 1 to 100.") @Max(value = 100, message = "Use a number from 1 to 100.") Integer servings,
			@Schema(description = "Show which lines this batch has, rather than the lines one tap would add") UUID batchId) {
	}

	public record PreviewLine(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID lineId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The line as typed") String text,
			String name,
			@Schema(description = "Already scaled to the servings asked for") Double quantity,
			String unit,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean inCupboard,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean optional,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "It couldn't be read, so it is added as typed and not scaled") boolean needsCheck,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Ticked: on the list for this batch, or added by one tap") boolean chosen,
			@Schema(description = "The swap chosen for this cook, such as “Chilli flakes, soy sauce and honey”. The list gets what it uses instead") String instead) {
	}

	public record PreviewView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID recipeId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
			Integer servings,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The recipe already has a batch on the list") boolean onList,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<PreviewLine> lines) {
	}

	public record AddRecipeRequest(
			@NotNull(message = "Choose a recipe.") UUID recipeId,
			@Min(value = 1, message = "Use a number from 1 to 100.") @Max(value = 100, message = "Use a number from 1 to 100.") Integer servings,
			@Schema(description = "The lines to add. Leave out for one tap: every line not optional and not in the cupboard") @Size(max = 300) List<UUID> lineIds,
			@Schema(description = "Needed when the recipe is already on the list. Without it the answer is 409") Boolean anotherBatch) {
	}

	public record AddRecipeResult(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) ListView list,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID batchId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "How many rows were added to or topped up") int added,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Names left off because they're in the cupboard") List<String> skipped) {
	}

	public record BatchLinesRequest(@NotNull(message = "Choose the lines.") @Size(max = 300) List<UUID> lineIds) {
	}

	public record AddItemRequest(
			@Schema(description = "As typed, such as “2 lemons”. An amount at the start is kept") @Size(max = 200, message = "Use up to 200 characters.") String text,
			@Schema(description = "Instead of text, an ingredient the app already knows, such as one from the cupboard") UUID ingredientId) {
	}

	public record ItemUpdate(
			@NotNull(message = "Send the version you changed.") Long version,
			Boolean checked,
			@Schema(description = "Moves it under this shop. Doesn't pin it. On a ticked item, it also moves the purchase") UUID shopId,
			@Schema(description = "With checked: the shop being shopped at, where the purchase is recorded. Leave out to use the item's own shop") UUID boughtAt,
			@Schema(description = "Whether Finish shop puts this ingredient in the cupboard, from now on") Boolean keeps) {
	}

	public record FinishRequest(
			@Schema(description = "“Where did you get these?”: a shop for ticked items that had none") @Size(max = 300) List<@jakarta.validation.Valid ItemShop> shops) {
	}

	public record ItemShop(@NotNull UUID itemId, @NotNull UUID shopId) {
	}

	public record PinRequest(@NotNull(message = "Choose a shop.") UUID shopId) {
	}

	public record FinishResult(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) ListView list,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int cleared,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Names put in the cupboard") List<String> toCupboard) {
	}

	// --- changes made with poor signal, sent later

	@Schema(description = """
			One change made on the phone. It carries no version: the last change to reach the server wins, and a \
			change to an item that has gone is ignored. tick: itemId, checked, and boughtAt for the shop being shopped \
			at. move: itemId, shopId. keeps: itemId, keeps. add: text, and itemId, the phone's id for the new row. \
			remove: itemId. finish: itemIds, the items ticked on the phone, and shops for “Where did you get these?”""")
	public record ListChange(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Made on the phone. A change sent again with the same id has no effect") @NotNull(message = "Give each change an id.") UUID changeId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = { "tick", "move", "keeps", "add", "remove", "finish" })
			@NotNull(message = "Say what changed.") @jakarta.validation.constraints.Pattern(regexp = "tick|move|keeps|add|remove|finish", message = "Say what changed.") String type,
			@Schema(description = "When it was made on the phone. A tick's purchase has this time. Later than now counts as now") java.time.Instant at,
			UUID itemId,
			Boolean checked,
			UUID boughtAt,
			UUID shopId,
			Boolean keeps,
			@Size(max = 200, message = "Use up to 200 characters.") String text,
			@Size(max = 300) List<UUID> itemIds,
			@Size(max = 300) List<@jakarta.validation.Valid ItemShop> shops) {
	}

	public record ChangesRequest(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "In the order they were made")
			@NotNull(message = "Send the changes.") @Size(max = 500, message = "Send up to 500 changes at a time.") List<@NotNull @jakarta.validation.Valid ListChange> changes) {
	}

	@Schema(description = "What a finish change sent this time did. A finish already applied before isn't listed")
	public record Finished(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID changeId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) int cleared,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Names put in the cupboard") List<String> toCupboard) {
	}

	public record ChangesResult(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The list after every change") ListView list,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Finished> finished) {
	}

	public record CupboardItemView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID ingredientId,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean alwaysHave) {
	}

	public record CupboardAdd(@Size(max = 200, message = "Use up to 200 characters.") String name) {
	}

	public record CupboardUpdate(@NotNull Boolean alwaysHave) {
	}
}
