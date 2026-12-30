package uk.recipes.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class RecipeExtractorTests {

	private final RecipeExtractor extractor = new RecipeExtractor();

	private ExtractedRecipe read(String page) {
		try (InputStream in = getClass().getResourceAsStream("/pages/" + page)) {
			String html = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			return extractor.extract(html, URI.create("https://kitchen.example/" + page)).orElse(null);
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void readsJsonLdInAGraphWithSections() {
		ExtractedRecipe recipe = read("jsonld-graph.html");
		assertThat(recipe).isNotNull();
		assertThat(recipe.title()).isEqualTo("Smoky bean chilli & rice");
		assertThat(recipe.description()).isEqualTo("A cheap, smoky weeknight chilli.");
		assertThat(recipe.servings()).isEqualTo(4);
		assertThat(recipe.prepMinutes()).isEqualTo(15);
		assertThat(recipe.cookMinutes()).isEqualTo(65);
		assertThat(recipe.ingredients()).containsExactly("2 tbsp olive oil", "1 onion, finely chopped",
				"2 tsp smoked paprika", "2 x 400g tins kidney beans, drained", "400g tin chopped tomatoes",
				"½ tsp chilli flakes", "Salt & pepper");
		assertThat(recipe.steps()).containsExactly("Heat the oil and fry the onion for 10 minutes.",
				"Stir in the paprika and chilli flakes for 1 minute.", "Add the beans and tomatoes. Simmer for 45 minutes.",
				"Season and serve with rice.");
	}

	@Test
	void findsThePicture() {
		assertThat(read("jsonld-graph.html").imageUrl()).isEqualTo("https://kitchen.example/chilli.jpg");
		assertThat(read("microdata.html").imageUrl()).as("relative, from microdata").isEqualTo("https://kitchen.example/soup.jpg");
		URI base = URI.create("https://kitchen.example/recipes/pie");
		String steps = "\"recipeIngredient\": [\"1 egg\"]";
		for (String[] c : new String[][] {
				{ "\"image\": {\"@type\": \"ImageObject\", \"url\": \"/pie.webp\"}", "https://kitchen.example/pie.webp" },
				{ "\"image\": [{\"url\": \"https://cdn.example/a.jpg\"}, \"https://cdn.example/b.jpg\"]", "https://cdn.example/a.jpg" },
				{ "\"image\": \"data:image/png;base64,AAAA\"", null },
				{ "\"image\": \"\"", null } }) {
			String html = "<script type=\"application/ld+json\">{\"@type\": \"Recipe\", " + c[0] + ", " + steps + "}</script>";
			assertThat(extractor.extract(html, base).orElseThrow().imageUrl()).as(c[0]).isEqualTo(c[1]);
		}
		String withShareImage = "<meta property=\"og:image\" content=\"https://cdn.example/share.jpg\">"
				+ "<script type=\"application/ld+json\">{\"@type\": \"Recipe\", " + steps + "}</script>";
		assertThat(extractor.extract(withShareImage, base).orElseThrow().imageUrl()).isEqualTo("https://cdn.example/share.jpg");
	}

	@Test
	void readsATopLevelArrayWithOlderFieldNames() {
		ExtractedRecipe recipe = read("jsonld-array.html");
		assertThat(recipe.title()).isEqualTo("Lemon drizzle traybake");
		assertThat(recipe.servings()).isEqualTo(16);
		assertThat(recipe.prepMinutes()).isNull();
		assertThat(recipe.cookMinutes()).as("total time when that's all there is").isEqualTo(50);
		assertThat(recipe.ingredients()).hasSize(5).startsWith("225g butter, softened");
		assertThat(recipe.steps()).containsExactly("1. Heat the oven to 180°C.", "2. Beat everything together until smooth.",
				"3. Bake for 35 minutes, then pour over the drizzle.");
	}

	@Test
	void readsMicrodataWithoutTakingNestedNames() {
		ExtractedRecipe recipe = read("microdata.html");
		assertThat(recipe.title()).isEqualTo("Leek and potato soup");
		assertThat(recipe.description()).isEqualTo("Thick, comforting and freezes well.");
		assertThat(recipe.servings()).isEqualTo(6);
		assertThat(recipe.prepMinutes()).isEqualTo(10);
		assertThat(recipe.cookMinutes()).isEqualTo(30);
		assertThat(recipe.ingredients()).containsExactly("3 leeks, sliced", "500g floury potatoes, diced", "40g butter",
				"1.2 litres vegetable stock", "100ml single cream (optional)");
		assertThat(recipe.steps()).containsExactly("Soften the leeks in the butter for 10 minutes.",
				"Add the potatoes and stock. Simmer for 20 minutes.", "Blend, then stir in the cream.");
	}

	@Test
	void fallsBackToMicrodataWhenJsonLdIsBroken() {
		ExtractedRecipe recipe = read("jsonld-broken-microdata.html");
		assertThat(recipe.title()).isEqualTo("Flapjacks");
		assertThat(recipe.servings()).isEqualTo(12);
		assertThat(recipe.cookMinutes()).isEqualTo(40);
		assertThat(recipe.ingredients()).containsExactly("250g rolled oats", "125g butter", "125g golden syrup");
		assertThat(recipe.steps()).containsExactly("Melt the butter and syrup.",
				"Stir in the oats, press into a tin and bake for 25 minutes.");
	}

	@Test
	void findsNothingOnAPageWithoutRecipeData() {
		assertThat(read("no-recipe.html")).isNull();
		assertThat(extractor.extract("<p>Not html at all", URI.create("https://kitchen.example/"))).isEmpty();
	}

	@Test
	void readsDurationsAndYields() {
		assertThat(RecipeExtractor.minutes("PT1H20M")).isEqualTo(80);
		assertThat(RecipeExtractor.minutes("P0DT0H45M")).isEqualTo(45);
		assertThat(RecipeExtractor.minutes("PT90S")).isEqualTo(2);
		assertThat(RecipeExtractor.minutes("1 hr 15 mins")).isEqualTo(75);
		assertThat(RecipeExtractor.minutes("PT0M")).isNull();
		assertThat(RecipeExtractor.minutes("soon")).isNull();
		assertThat(RecipeExtractor.servings("Serves 4-6")).isEqualTo(4);
		assertThat(RecipeExtractor.servings("about 1000")).isNull();
		assertThat(RecipeExtractor.servings("a few")).isNull();
	}
}
