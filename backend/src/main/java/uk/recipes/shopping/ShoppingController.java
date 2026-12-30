package uk.recipes.shopping;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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
import uk.recipes.auth.HomeHousehold;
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

	private final HomeHousehold home;
	private final ShoppingListService list;
	private final ShopService shops;
	private final CupboardService cupboard;
	private final ShopLearning learning;
	private final ListChanges changes;

	ShoppingController(HomeHousehold home, ShoppingListService list, ShopService shops, CupboardService cupboard, ShopLearning learning,
			ListChanges changes) {
		this.home = home;
		this.list = list;
		this.shops = shops;
		this.cupboard = cupboard;
		this.learning = learning;
		this.changes = changes;
	}

	// --- the list

	@GetMapping("/api/list")
	ListView list() {
		return list.view(home.id());
	}

	@Operation(summary = "What adding a recipe would put on the list", description = "Saves nothing.")
	@PostMapping("/api/list/preview")
	PreviewView preview(@Valid @RequestBody PreviewRequest body) {
		return list.preview(home.id(), body);
	}

	@Operation(summary = "Add a recipe to the list", description = "With no lineIds, adds everything not optional and not in the cupboard.")
	@PostMapping("/api/list/recipes")
	@ResponseStatus(HttpStatus.CREATED)
	AddRecipeResult addRecipe(@Valid @RequestBody AddRecipeRequest body) {
		return list.addRecipe(home.id(), body);
	}

	@Operation(summary = "Change which of a recipe's lines a batch puts on the list")
	@PutMapping("/api/list/batches/{batchId}")
	ListView changeBatch(@PathVariable UUID batchId,
			@Valid @RequestBody BatchLinesRequest body) {
		return list.changeBatch(home.id(), batchId, body.lineIds());
	}

	@Operation(summary = "Take one recipe off the list", description = "Other recipes’ amounts stay.")
	@DeleteMapping("/api/list/batches/{batchId}")
	ListView removeBatch(@PathVariable UUID batchId) {
		return list.removeBatch(home.id(), batchId);
	}

	@PostMapping("/api/list/items")
	@ResponseStatus(HttpStatus.CREATED)
	ListView addItem(@Valid @RequestBody AddItemRequest body) {
		return list.addItem(home.id(), body);
	}

	@Operation(summary = "Tick, untick, move to a shop, or say whether it keeps")
	@PatchMapping("/api/list/items/{id}")
	ListView updateItem(@PathVariable UUID id,
			@Valid @RequestBody ItemUpdate body) {
		return list.updateItem(home.id(), id, body);
	}

	@DeleteMapping("/api/list/items/{id}")
	ListView removeItem(@PathVariable UUID id) {
		return list.removeItem(home.id(), id);
	}

	@Operation(summary = "Finish shop", description = "Clears ticked items and puts those that keep in the cupboard.")
	@PostMapping("/api/list/finish")
	FinishResult finish(@Valid @RequestBody(required = false) ShoppingApi.FinishRequest body) {
		java.util.Map<UUID, UUID> given = new java.util.LinkedHashMap<>();
		if (body != null && body.shops() != null) {
			body.shops().forEach(s -> given.put(s.itemId(), s.shopId()));
		}
		return list.finish(home.id(), given);
	}

	@Operation(summary = "Send changes made with poor signal", description = """
			Applies each change once, in order, and returns the list. A change sent again has no effect; one that \
			can't apply, such as to an item since deleted, is skipped.""")
	@PostMapping("/api/list/changes")
	ShoppingApi.ChangesResult changes(@Valid @RequestBody ShoppingApi.ChangesRequest body) {
		return changes.apply(home.id(), body.changes());
	}

	// --- shops

	@Operation(summary = "Your shops, main shop first")
	@GetMapping("/api/shops")
	List<ShopView> shops() {
		return shops.yours(home.id());
	}

	@Operation(summary = "Add a shop", description = "A big chain's name uses the chain; any other is a local shop.")
	@PostMapping("/api/shops")
	@ResponseStatus(HttpStatus.CREATED)
	List<ShopView> addShop(@Valid @RequestBody ShopRequest body) {
		return shops.add(home.id(), body.name());
	}

	@PatchMapping("/api/shops/{id}")
	List<ShopView> moveShop(@PathVariable UUID id,
			@Valid @RequestBody ShopMove body) {
		return shops.move(home.id(), id, body.position());
	}

	@DeleteMapping("/api/shops/{id}")
	List<ShopView> removeShop(@PathVariable UUID id) {
		return shops.remove(home.id(), id);
	}

	@Operation(summary = "Always put an ingredient under this shop", description = "Moves it on the list now too.")
	@PutMapping("/api/ingredients/{id}/shop-pin")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void pin(@PathVariable UUID id, @Valid @RequestBody ShoppingApi.PinRequest body) {
		learning.pin(home.id(), id, body.shopId());
	}

	@Operation(summary = "Go back to the shop learned from purchases")
	@DeleteMapping("/api/ingredients/{id}/shop-pin")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unpin(@PathVariable UUID id) {
		learning.unpin(home.id(), id);
	}

	// --- cupboard

	@GetMapping("/api/cupboard")
	List<CupboardItemView> cupboard() {
		return cupboard.items(home.id());
	}

	@PostMapping("/api/cupboard")
	@ResponseStatus(HttpStatus.CREATED)
	List<CupboardItemView> addToCupboard(@Valid @RequestBody CupboardAdd body) {
		return cupboard.add(home.id(), body.name());
	}

	@Operation(summary = "Mark as always have, or not")
	@PutMapping("/api/cupboard/{ingredientId}")
	List<CupboardItemView> updateCupboard(@PathVariable UUID ingredientId,
			@Valid @RequestBody CupboardUpdate body) {
		return cupboard.setAlwaysHave(home.id(), ingredientId, body.alwaysHave());
	}

	@Operation(summary = "Take out of the cupboard", description = "With addToList, “Run out”: it goes on the list too.")
	@DeleteMapping("/api/cupboard/{ingredientId}")
	List<CupboardItemView> removeFromCupboard(@PathVariable UUID ingredientId,
			@RequestParam(defaultValue = "false") boolean addToList) {
		return cupboard.remove(home.id(), ingredientId, addToList);
	}
}
