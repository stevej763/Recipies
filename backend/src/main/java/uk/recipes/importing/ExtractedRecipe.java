package uk.recipes.importing;

import java.util.List;

/** What was read from a page or pasted text, before the user checks it. Lines are plain text. */
record ExtractedRecipe(String title, String description, Integer servings, Integer prepMinutes, Integer cookMinutes,
		List<String> ingredients, List<String> steps) {

	boolean hasContent() {
		return !ingredients.isEmpty() || !steps.isEmpty();
	}
}
