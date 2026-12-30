package uk.recipes.importing;

import java.util.List;

/**
 * What was read from a page or pasted text, before the user checks it. Lines are plain text. A page's
 * picture is kept as its absolute address, to be fetched once; text and photos have none.
 */
record ExtractedRecipe(String title, String description, Integer servings, Integer prepMinutes, Integer cookMinutes,
		List<String> ingredients, List<String> steps, String imageUrl) {

	ExtractedRecipe(String title, String description, Integer servings, Integer prepMinutes, Integer cookMinutes,
			List<String> ingredients, List<String> steps) {
		this(title, description, servings, prepMinutes, cookMinutes, ingredients, steps, null);
	}

	boolean hasContent() {
		return !ingredients.isEmpty() || !steps.isEmpty();
	}

	ExtractedRecipe withImageUrl(String url) {
		return new ExtractedRecipe(title, description, servings, prepMinutes, cookMinutes, ingredients, steps, url);
	}
}
