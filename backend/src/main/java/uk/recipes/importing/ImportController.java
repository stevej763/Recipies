package uk.recipes.importing;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import uk.recipes.auth.SignedInUser;
import uk.recipes.importing.ImportApi.ImportView;
import uk.recipes.importing.ImportApi.LinkRequest;
import uk.recipes.importing.ImportApi.TextRequest;
import uk.recipes.recipe.RecipeApi.RecipeRequest;
import uk.recipes.recipe.RecipeApi.RecipeView;

@RestController
class ImportController {

	private final ImportService imports;

	ImportController(ImportService imports) {
		this.imports = imports;
	}

	/**
	 * Reads the recipe data on a web page into a draft. A page that can't be used gets 422 with
	 * {@code "pasteInstead": true}, and the app offers to sort pasted text instead.
	 */
	@PostMapping("/api/imports/link")
	@ResponseStatus(HttpStatus.CREATED)
	ImportView link(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody LinkRequest body) {
		return imports.fromLink(user.householdId(), body.url());
	}

	/** Sorts pasted text into name, ingredients and method, as a draft. */
	@PostMapping("/api/imports/text")
	@ResponseStatus(HttpStatus.CREATED)
	ImportView text(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody TextRequest body) {
		return imports.fromText(user.householdId(), body.text());
	}

	@GetMapping("/api/imports/{id}")
	ImportView get(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		return imports.get(user.householdId(), id);
	}

	@DeleteMapping("/api/imports/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void discard(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		imports.discard(user.householdId(), id);
	}

	/** Saves the checked recipe and deletes the draft. */
	@PostMapping("/api/imports/{id}/save")
	@ResponseStatus(HttpStatus.CREATED)
	RecipeView save(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@Valid @RequestBody RecipeRequest body) {
		return imports.save(user.householdId(), id, body);
	}
}
