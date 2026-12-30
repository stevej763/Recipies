package uk.recipes.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import uk.recipes.ai.IdeasService.PhotoReading;
import uk.recipes.ai.IdeasService.ReadLine;
import uk.recipes.importing.ImportApi.DraftLine;
import uk.recipes.importing.PhotoRecipeReader.PhotoRead;
import uk.recipes.ingredient.IngredientLineParser;

class PhotoRecipeReaderTests {

	private final PhotoRecipeReader reader = new PhotoRecipeReader(new IngredientLineParser());

	private static PhotoReading page(ReadLine... ingredients) {
		return new PhotoReading(true, "Halloumi & pepper traybake", 4, null, 30, Arrays.asList(ingredients),
				List.of("Slice everything and toss with the harissa.", "Roast for 30 minutes."));
	}

	private static ReadLine sure(String text) {
		return new ReadLine(text, false);
	}

	private static ReadLine unsure(String text) {
		return new ReadLine(text, true);
	}

	private static List<String> toCheck(PhotoRead read) {
		return read.lines().stream().filter(DraftLine::needsCheck).map(DraftLine::text).toList();
	}

	@Test
	void turnsTheReadingIntoARecipe() {
		PhotoRead read = reader.read(page(sure("2 blocks halloumi"), sure("3 red peppers")), true);
		assertThat(read.recipe().title()).isEqualTo("Halloumi & pepper traybake");
		assertThat(read.recipe().servings()).isEqualTo(4);
		assertThat(read.recipe().cookMinutes()).isEqualTo(30);
		assertThat(read.lines()).extracting(DraftLine::text).containsExactly("2 blocks halloumi", "3 red peppers");
		assertThat(read.recipe().steps()).containsExactly("Slice everything and toss with the harissa.", "Roast for 30 minutes.");
		assertThat(toCheck(read)).isEmpty();
		assertThat(read.readBadly()).isFalse();
	}

	@Test
	void withOnlyTheIngredientsMarkedTheMethodIsLeftOut() {
		assertThat(reader.read(page(sure("2 blocks halloumi")), false).recipe().steps()).isEmpty();
	}

	@Test
	void marksEveryFractionHoweverItWasRead() {
		PhotoRead read = reader.read(page(sure("½ tsp dried oregano"), sure("11/4 tsp salt"), sure("3/4 cup water"),
				sure("1⅓ cups milk"), sure("2 tbsp harissa")), true);
		assertThat(toCheck(read)).containsExactly("½ tsp dried oregano", "11/4 tsp salt", "3/4 cup water", "1⅓ cups milk");
		// Lines marked only for a fraction don't make it a bad read.
		assertThat(read.readBadly()).isFalse();
	}

	@Test
	void marksLinesTheReaderWasUnsureOf() {
		PhotoRead read = reader.read(page(sure("2 blocks halloumi"), unsure("2 tbsp harlssa")), true);
		assertThat(toCheck(read)).containsExactly("2 tbsp harlssa");
	}

	@Test
	void marksAnAmountThatLooksMisreadOrMissing() {
		PhotoRead read = reader.read(page(sure("l red onion"), sure("tsp dried oregano"), sure("2 tins butter beans"),
				sure("1 lime"), sure("3 red peppers")), true);
		assertThat(toCheck(read)).containsExactly("l red onion", "tsp dried oregano");
	}

	@Test
	void marksAmountsThatDisagreeOrHaveAStrayLetterOrNumber() {
		PhotoRead read = reader.read(page(sure("100 g (32 oz) butter"), sure("100 g (3½ oz) plain flour"),
				sure("325 g (π1 oz) penne"), sure("25 8 (1 oz) margarine"), sure("900g/2 lb chuck steak"),
				sure("500 ml (17 fl oz) passata"), sure("125 g (4 oz) caster sugar")), true);
		assertThat(toCheck(read)).containsExactly("100 g (32 oz) butter", "100 g (3½ oz) plain flour",
				"325 g (π1 oz) penne", "25 8 (1 oz) margarine");
	}

	@Test
	void readBadlyWhenAtLeastHalfTheLinesAreUnsure() {
		PhotoRead read = reader.read(page(unsure("2 bl0cks hall0umi"), unsure("3 rcd pcppcrs"), sure("1 lime"),
				sure("½ tsp salt")), true);
		assertThat(read.readBadly()).isTrue();
	}

	@Test
	void readBadlyWhenNoIngredientsWereFoundOrItIsntARecipe() {
		assertThat(reader.read(page(), true).readBadly()).isTrue();
		PhotoReading notARecipe = new PhotoReading(false, null, null, null, null, List.of(sure("Tickets £5")), List.of());
		assertThat(reader.read(notARecipe, true).readBadly()).isTrue();
	}

	@Test
	void takesTheServingsFromTheTopOfTheIngredients() {
		PhotoReading pasta = new PhotoReading(true, "Pasta bake", null, null, null,
				List.of(sure("Serves 6"), sure("300 g penne"), sure("1 tin tomatoes")), List.of());
		PhotoRead read = reader.read(pasta, true);
		assertThat(read.recipe().servings()).isEqualTo(6);
		assertThat(read.lines()).extracting(DraftLine::text).containsExactly("300 g penne", "1 tin tomatoes");
	}

	@Test
	void comparesMetricAndImperialAmountsLoosely() {
		assertThat(PhotoRecipeReader.amountsDisagree("25-40g/1-1½ oz butter")).isFalse();
		assertThat(PhotoRecipeReader.amountsDisagree("300ml/½ pint milk")).isFalse();
		assertThat(PhotoRecipeReader.amountsDisagree("75g/3 oz clarified butter")).isFalse();
		assertThat(PhotoRecipeReader.amountsDisagree("284 ml (10 fl oz) double cream")).isFalse();
		assertThat(PhotoRecipeReader.amountsDisagree("1.5 kg (3 lb) potatoes")).isFalse();
		assertThat(PhotoRecipeReader.amountsDisagree("150 g (15 oz) sugar")).isTrue();
	}
}
