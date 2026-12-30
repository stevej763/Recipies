package uk.recipes.ingredient;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
import uk.recipes.ingredient.HelpApi.HelpView;
import uk.recipes.ingredient.HelpApi.IngredientMatch;
import uk.recipes.ingredient.HelpApi.MergeRequest;
import uk.recipes.ingredient.HelpApi.SwapRequest;
import uk.recipes.ingredient.HelpApi.VerdictRequest;

@RestController
class IngredientHelpController {

	private final IngredientHelpService help;
	private final IngredientIdeas ideas;

	IngredientHelpController(IngredientHelpService help, IngredientIdeas ideas) {
		this.help = help;
		this.ideas = ideas;
	}

	@Operation(summary = "Find ingredients by name or other name", description = "Up to 10, best match first.")
	@GetMapping("/api/ingredients")
	List<IngredientMatch> search(@AuthenticationPrincipal SignedInUser user, @RequestParam(defaultValue = "") String q) {
		return help.search(user.householdId(), q.length() > 100 ? q.substring(0, 100) : q);
	}

	@Operation(summary = "The ingredient help panel", description = "With recipeId, says which swap that recipe's next cook uses.")
	@GetMapping("/api/ingredients/{id}/help")
	HelpView help(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@RequestParam(required = false) UUID recipeId) {
		return help.help(user.householdId(), id, recipeId);
	}

	@Operation(summary = "Ask for more ideas", description = "Swaps from AI, only when the user taps. Sends the ingredient, "
			+ "its line and title in recipeId's recipe, and the cupboard's ingredient names. Asked again within 90 days, "
			+ "the same answer comes back without a new call. 409 with aiOff or aiLimit when AI can't be asked; 503 when "
			+ "it gave no usable answer.")
	@PostMapping("/api/ingredients/{id}/ideas")
	HelpView ideas(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@RequestParam(required = false) UUID recipeId) {
		return ideas.swaps(user.householdId(), id, recipeId);
	}

	@Operation(summary = "Look on the web for places to buy it", description = "Up to two web searches, located in "
			+ "Great Britain, skipping the big supermarkets' own sites. Sends only the ingredient's name. Reused for 90 days; "
			+ "errors as for ideas.")
	@PostMapping("/api/ingredients/{id}/places")
	HelpView places(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@RequestParam(required = false) UUID recipeId) {
		return ideas.places(user.householdId(), id, recipeId);
	}

	@Operation(summary = "Same as another ingredient", description = "This one goes, and its recipes, list items, purchases and cupboard move to keepId. Only your own ingredients can go.")
	@PostMapping("/api/ingredients/{id}/merge")
	IngredientMatch merge(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@Valid @RequestBody MergeRequest body) {
		return help.merge(user.householdId(), id, body.keepId());
	}

	@Operation(summary = "Mark a swap as worked, or not", description = "Swaps that didn't work are hidden.")
	@PutMapping("/api/substitutions/{id}/verdict")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void verdict(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id, @Valid @RequestBody VerdictRequest body) {
		help.verdict(user.householdId(), id, body.worked());
	}

	@Operation(summary = "Use this instead", description = "For the next cook of this recipe, and on the list now. The recipe itself is unchanged. Ends when that cook is logged.")
	@PutMapping("/api/recipes/{id}/swaps/{ingredientId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void useSwap(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id, @PathVariable UUID ingredientId,
			@Valid @RequestBody SwapRequest body) {
		help.useSwap(user.householdId(), id, ingredientId, body.substitutionId());
	}

	@Operation(summary = "Go back to the recipe's own ingredient")
	@DeleteMapping("/api/recipes/{id}/swaps/{ingredientId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void endSwap(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id, @PathVariable UUID ingredientId) {
		help.endSwap(user.householdId(), id, ingredientId);
	}
}
