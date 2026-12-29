package uk.recipes.recipe;

import java.util.List;
import java.util.Locale;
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

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import uk.recipes.auth.SignedInUser;
import uk.recipes.recipe.RecipeApi.CoverRequest;
import uk.recipes.recipe.RecipeApi.RecipeRequest;
import uk.recipes.recipe.RecipeApi.RecipeSummary;
import uk.recipes.recipe.RecipeApi.RecipeView;
import uk.recipes.recipe.RecipeApi.Show;
import uk.recipes.web.ProblemException;

@RestController
class RecipeController {

	private final RecipeService recipes;
	private final RecipeSearch search;

	RecipeController(RecipeService recipes, RecipeSearch search) {
		this.recipes = recipes;
		this.search = search;
	}

	@GetMapping("/api/recipes")
	List<RecipeSummary> list(@AuthenticationPrincipal SignedInUser user,
			@Parameter(description = "Words to find in the title, an ingredient or a tag") @RequestParam(required = false) String q,
			@Parameter(schema = @Schema(allowableValues = { "all", "made", "not-made", "few-to-buy" })) @RequestParam(defaultValue = "all") String show) {
		if (q != null && q.length() > 200) {
			throw ProblemException.field("q", "Search for fewer words.");
		}
		return search.find(user.householdId(), q, show(show));
	}

	@PostMapping("/api/recipes")
	@ResponseStatus(HttpStatus.CREATED)
	RecipeView create(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody RecipeRequest body) {
		return recipes.create(user.householdId(), body);
	}

	@GetMapping("/api/recipes/{id}")
	RecipeView get(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		return recipes.get(user.householdId(), id);
	}

	@PutMapping("/api/recipes/{id}")
	RecipeView update(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@Valid @RequestBody RecipeRequest body) {
		return recipes.update(user.householdId(), id, body);
	}

	@DeleteMapping("/api/recipes/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		recipes.archive(user.householdId(), id);
	}

	/** Undo after deleting. */
	@PostMapping("/api/recipes/{id}/restore")
	RecipeView restore(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		return recipes.restore(user.householdId(), id);
	}

	@PutMapping("/api/recipes/{id}/cover")
	RecipeView setCover(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@RequestBody CoverRequest body) {
		return recipes.setCover(user.householdId(), id, body.photoId());
	}

	private static Show show(String value) {
		return switch (value.toLowerCase(Locale.ROOT)) {
			case "all" -> Show.ALL;
			case "made" -> Show.MADE;
			case "not-made" -> Show.NOT_MADE;
			case "few-to-buy" -> Show.FEW_TO_BUY;
			default -> throw ProblemException.field("show", "Choose all, made, not-made or few-to-buy.");
		};
	}
}
