package uk.recipes.importing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextSorterTests {

	private final TextSorter sorter = new TextSorter(new uk.recipes.ingredient.IngredientLineParser());

	@Test
	void usesHeadingsWhenThereAreSome() {
		ExtractedRecipe recipe = sorter.sort("""
				Halloumi and pepper traybake

				Serves 4
				Prep time: 15 mins
				Cook time: 1 hr 5 mins

				Ingredients
				2 blocks halloumi
				3 red peppers
				For the dressing:
				2 tbsp harissa
				Salt

				Method:
				1. Slice everything and toss with the harissa.
				2. Roast at 200°C for 30 minutes.
				""");
		assertThat(recipe.title()).isEqualTo("Halloumi and pepper traybake");
		assertThat(recipe.servings()).isEqualTo(4);
		assertThat(recipe.prepMinutes()).isEqualTo(15);
		assertThat(recipe.cookMinutes()).isEqualTo(65);
		assertThat(recipe.ingredients()).containsExactly("2 blocks halloumi", "3 red peppers", "For the dressing:",
				"2 tbsp harissa", "Salt");
		assertThat(recipe.steps()).containsExactly("1. Slice everything and toss with the harissa.",
				"2. Roast at 200°C for 30 minutes.");
	}

	@Test
	void sortsLinesWithoutHeadings() {
		ExtractedRecipe recipe = sorter.sort("""
				Quick tomato pasta
				200g spaghetti
				1 tin chopped tomatoes
				2 cloves garlic, sliced
				Olive oil
				Basil leaves, to serve
				Cook the spaghetti in plenty of salted water until just tender.
				Meanwhile, fry the garlic in the oil, add the tomatoes and simmer for 10 minutes.
				Toss together and top with basil.
				""");
		assertThat(recipe.title()).isEqualTo("Quick tomato pasta");
		assertThat(recipe.ingredients()).containsExactly("200g spaghetti", "1 tin chopped tomatoes",
				"2 cloves garlic, sliced", "Olive oil", "Basil leaves, to serve");
		assertThat(recipe.steps()).hasSize(3).first().asString().startsWith("Cook the spaghetti");
	}

	@Test
	void numberedStepsAreSteps() {
		ExtractedRecipe recipe = sorter.sort("""
				Eggy bread
				2 eggs
				2 slices bread
				1. Beat the eggs.
				2. Soak the bread and fry.
				""");
		assertThat(recipe.ingredients()).containsExactly("2 eggs", "2 slices bread");
		assertThat(recipe.steps()).containsExactly("1. Beat the eggs.", "2. Soak the bread and fry.");
	}

	@Test
	void startsWithAnIngredientWhenThereIsNoName() {
		ExtractedRecipe recipe = sorter.sort("400g firm tofu\n2 tbsp doubanjiang\nFry the tofu gently for five minutes until golden.");
		assertThat(recipe.title()).isNull();
		assertThat(recipe.ingredients()).containsExactly("400g firm tofu", "2 tbsp doubanjiang");
		assertThat(recipe.steps()).hasSize(1);
	}

	@Test
	void understandsOtherHeadingWords() {
		ExtractedRecipe recipe = sorter.sort("You will need:\n• 1 lemon\n• 2 eggs\nDirections\nWhisk.\nServe.");
		assertThat(recipe.ingredients()).containsExactly("• 1 lemon", "• 2 eggs");
		assertThat(recipe.steps()).containsExactly("Whisk.", "Serve.");
	}
}
