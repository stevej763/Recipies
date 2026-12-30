package uk.recipes.shopping;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import uk.recipes.auth.SignedInUser;
import uk.recipes.shopping.ShoppingApi.AddItemRequest;
import uk.recipes.shopping.ShoppingApi.AddRecipeRequest;
import uk.recipes.shopping.ShoppingApi.AddRecipeResult;
import uk.recipes.shopping.ShoppingApi.BatchLinesRequest;
import uk.recipes.shopping.ShoppingApi.CupboardAdd;
import uk.recipes.shopping.ShoppingApi.CupboardItemView;
import uk.recipes.shopping.ShoppingApi.CupboardUpdate;
import uk.recipes.shopping.ShoppingApi.FinishResult;
import uk.recipes.shopping.ShoppingApi.ItemUpdate;
import uk.recipes.shopping.ShoppingApi.ListView;
import uk.recipes.shopping.ShoppingApi.PreviewRequest;
import uk.recipes.shopping.ShoppingApi.PreviewView;
import uk.recipes.shopping.ShoppingApi.ShopMove;
import uk.recipes.shopping.ShoppingApi.ShopRequest;
import uk.recipes.shopping.ShoppingApi.ShopView;

@RestController
class ShoppingController {

	private final ShoppingListService list;
	private final ShopService shops;
	private final CupboardService cupboard;
	private final ShopLearning learning;
	private final ListChanges changes;

	ShoppingController(ShoppingListService list, ShopService shops, CupboardService cupboard, ShopLearning learning,
			ListChanges changes) {
		this.list = list;
		this.shops = shops;
		this.cupboard = cupboard;
		this.learning = learning;
		this.changes = changes;
	}

	// --- the list

	@GetMapping("/api/list")
	ListView list(@AuthenticationPrincipal SignedInUser user) {
		return list.view(user.householdId());
	}

	@Operation(summary = "What adding a recipe would put on the list", description = "Saves nothing.")
	@PostMapping("/api/list/preview")
	PreviewView preview(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody PreviewRequest body) {
		return list.preview(user.householdId(), body);
	}

	@Operation(summary = "Add a recipe to the list", description = "With no lineIds, adds everything not optional and not in the cupboard.")
	@PostMapping("/api/list/recipes")
	@ResponseStatus(HttpStatus.CREATED)
	AddRecipeResult addRecipe(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody AddRecipeRequest body) {
		return list.addRecipe(user.householdId(), body);
	}

	@Operation(summary = "Change which of a recipe's lines a batch puts on the list")
	@PutMapping("/api/list/batches/{batchId}")
	ListView changeBatch(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID batchId,
			@Valid @RequestBody BatchLinesRequest body) {
		return list.changeBatch(user.householdId(), batchId, body.lineIds());
	}

	@Operation(summary = "Take one recipe off the list", description = "Other recipes’ amounts stay.")
	@DeleteMapping("/api/list/batches/{batchId}")
	ListView removeBatch(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID batchId) {
		return list.removeBatch(user.householdId(), batchId);
	}

	@PostMapping("/api/list/items")
	@ResponseStatus(HttpStatus.CREATED)
	ListView addItem(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody AddItemRequest body) {
		return list.addItem(user.householdId(), body);
	}

	@Operation(summary = "Tick, untick, move to a shop, or say whether it keeps")
	@PatchMapping("/api/list/items/{id}")
	ListView updateItem(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@Valid @RequestBody ItemUpdate body) {
		return list.updateItem(user.householdId(), id, body);
	}

	@DeleteMapping("/api/list/items/{id}")
	ListView removeItem(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		return list.removeItem(user.householdId(), id);
	}

	@Operation(summary = "Finish shop", description = "Clears ticked items and puts those that keep in the cupboard.")
	@PostMapping("/api/list/finish")
	FinishResult finish(@AuthenticationPrincipal SignedInUser user,
			@Valid @RequestBody(required = false) ShoppingApi.FinishRequest body) {
		java.util.Map<UUID, UUID> given = new java.util.LinkedHashMap<>();
		if (body != null && body.shops() != null) {
			body.shops().forEach(s -> given.put(s.itemId(), s.shopId()));
		}
		return list.finish(user.householdId(), given);
	}

	@Operation(summary = "Send changes made with poor signal", description = """
			Applies each change once, in order, and returns the list. A change sent again has no effect; one that \
			can't apply, such as to an item since deleted, is skipped.""")
	@PostMapping("/api/list/changes")
	ShoppingApi.ChangesResult changes(@AuthenticationPrincipal SignedInUser user,
			@Valid @RequestBody ShoppingApi.ChangesRequest body) {
		return changes.apply(user.householdId(), body.changes());
	}

	// --- shops

	@Operation(summary = "Your shops, main shop first")
	@GetMapping("/api/shops")
	List<ShopView> shops(@AuthenticationPrincipal SignedInUser user) {
		return shops.yours(user.householdId());
	}

	@Operation(summary = "Add a shop", description = "A big chain's name uses the chain; any other is a local shop.")
	@PostMapping("/api/shops")
	@ResponseStatus(HttpStatus.CREATED)
	List<ShopView> addShop(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody ShopRequest body) {
		return shops.add(user.householdId(), body.name());
	}

	@PatchMapping("/api/shops/{id}")
	List<ShopView> moveShop(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@Valid @RequestBody ShopMove body) {
		return shops.move(user.householdId(), id, body.position());
	}

	@DeleteMapping("/api/shops/{id}")
	List<ShopView> removeShop(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		return shops.remove(user.householdId(), id);
	}

	@Operation(summary = "Always put an ingredient under this shop", description = "Moves it on the list now too.")
	@PutMapping("/api/ingredients/{id}/shop-pin")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void pin(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id, @Valid @RequestBody ShoppingApi.PinRequest body) {
		learning.pin(user.householdId(), id, body.shopId());
	}

	@Operation(summary = "Go back to the shop learned from purchases")
	@DeleteMapping("/api/ingredients/{id}/shop-pin")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unpin(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		learning.unpin(user.householdId(), id);
	}

	// --- cupboard

	@GetMapping("/api/cupboard")
	List<CupboardItemView> cupboard(@AuthenticationPrincipal SignedInUser user) {
		return cupboard.items(user.householdId());
	}

	@PostMapping("/api/cupboard")
	@ResponseStatus(HttpStatus.CREATED)
	List<CupboardItemView> addToCupboard(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody CupboardAdd body) {
		return cupboard.add(user.householdId(), body.name());
	}

	@Operation(summary = "Mark as always have, or not")
	@PutMapping("/api/cupboard/{ingredientId}")
	List<CupboardItemView> updateCupboard(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID ingredientId,
			@Valid @RequestBody CupboardUpdate body) {
		return cupboard.setAlwaysHave(user.householdId(), ingredientId, body.alwaysHave());
	}

	@Operation(summary = "Take out of the cupboard", description = "With addToList, “Run out”: it goes on the list too.")
	@DeleteMapping("/api/cupboard/{ingredientId}")
	List<CupboardItemView> removeFromCupboard(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID ingredientId,
			@RequestParam(defaultValue = "false") boolean addToList) {
		return cupboard.remove(user.householdId(), ingredientId, addToList);
	}
}
