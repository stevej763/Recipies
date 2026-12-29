package uk.recipes.ingredient;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class IngredientLineParserTests {

	private final IngredientLineParser parser = new IngredientLineParser();

	private static BigDecimal d(String value) {
		return value == null ? null : new BigDecimal(value);
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', nullValues = "-", textBlock = """
			200g plain flour                  | 200    | -   | g     | plain flour
			200 g plain flour                 | 200    | -   | g     | plain flour
			0.5 kg flour                      | 0.5    | -   | kg    | flour
			1.5kg potatoes                    | 1.5    | -   | kg    | potatoes
			500ml milk                        | 500    | -   | ml    | milk
			1 l whole milk                    | 1      | -   | l     | whole milk
			2 tbsp olive oil                  | 2      | -   | tbsp  | olive oil
			2 Tablespoons olive oil           | 2      | -   | tbsp  | olive oil
			3tbsp gochujang                   | 3      | -   | tbsp  | gochujang
			2 tsp. sugar                      | 2      | -   | tsp   | sugar
			1 teaspoon salt                   | 1      | -   | tsp   | salt
			½ tsp dried oregano               | 0.5    | -   | tsp   | dried oregano
			1½ tsp ground cumin               | 1.5    | -   | tsp   | ground cumin
			1 ½ tsp ground cumin              | 1.5    | -   | tsp   | ground cumin
			1 1/2 cups milk                   | 1.5    | -   | cup   | milk
			1/4 tsp chilli flakes             | 0.25   | -   | tsp   | chilli flakes
			1⁄3 cup rice                      | 0.3333 | -   | cup   | rice
			⅔ cup water                       | 0.6667 | -   | cup   | water
			2-3 cloves garlic                 | 2      | 3   | clove | garlic
			2 – 3 cloves garlic               | 2      | 3   | clove | garlic
			2 to 3 tbsp water                 | 2      | 3   | tbsp  | water
			8 chicken thighs                  | 8      | -   | -     | chicken thighs
			4 cloves garlic                   | 4      | -   | clove | garlic
			1 large onion                     | 1      | -   | -     | large onion
			2 garlic cloves                   | 2      | -   | -     | garlic cloves
			a pinch of salt                   | 1      | -   | pinch | salt
			A handful of basil leaves         | 1      | -   | handful | basil leaves
			1 can of coconut milk             | 1      | -   | tin   | coconut milk
			2 tins chickpeas                  | 2      | -   | tin   | chickpeas
			1 packet of noodles               | 1      | -   | pack  | noodles
			200g/7oz plain flour              | 200    | -   | g     | plain flour
			250 g / 9 oz spaghetti            | 250    | -   | g     | spaghetti
			100ml/3½fl oz double cream        | 100    | -   | ml    | double cream
			600g/1lb 5oz sweet potatoes       | 600    | -   | g     | sweet potatoes
			1.2 litres/2 pints stock          | 1.2    | -   | l     | stock
			3 eggs                            | 3      | -   | -     | eggs
			Salt and pepper                   | -      | -   | -     | Salt and pepper
			Juice of 1 lemon                  | -      | -   | -     | Juice of 1 lemon
			1 garlic bulb                     | 1      | -   | -     | garlic bulb
			""")
	void readsTheAmountUnitAndName(String line, String quantity, String max, String unit, String name) {
		ParsedLine parsed = parser.parse(line);
		assertThat(parsed.rawText()).isEqualTo(line);
		assertThat(parsed.isSection()).isFalse();
		if (quantity == null) {
			assertThat(parsed.quantity()).isNull();
		}
		else {
			assertThat(parsed.quantity()).isEqualByComparingTo(d(quantity));
		}
		if (max == null) {
			assertThat(parsed.quantityMax()).isNull();
		}
		else {
			assertThat(parsed.quantityMax()).isEqualByComparingTo(d(max));
		}
		assertThat(parsed.unit()).isEqualTo(unit);
		assertThat(parsed.name()).isEqualTo(name);
		assertThat(parsed.needsCheck()).isFalse();
	}

	@Test
	void splitsOffThePreparation() {
		ParsedLine parsed = parser.parse("1 onion, finely chopped");
		assertThat(parsed.name()).isEqualTo("onion");
		assertThat(parsed.preparation()).isEqualTo("finely chopped");

		ParsedLine bracketed = parser.parse("2 carrots (peeled)");
		assertThat(bracketed.name()).isEqualTo("carrots");
		assertThat(bracketed.preparation()).isEqualTo("peeled");
	}

	@Test
	void readsTinsAndPacksWithASize() {
		ParsedLine tins = parser.parse("2 x 400g tins chopped tomatoes");
		assertThat(tins.quantity()).isEqualByComparingTo("2");
		assertThat(tins.unit()).isEqualTo("tin");
		assertThat(tins.name()).isEqualTo("chopped tomatoes");
		assertThat(tins.preparation()).isEqualTo("400g each");

		ParsedLine drained = parser.parse("1 × 400g tin chickpeas, drained");
		assertThat(drained.quantity()).isEqualByComparingTo("1");
		assertThat(drained.unit()).isEqualTo("tin");
		assertThat(drained.name()).isEqualTo("chickpeas");
		assertThat(drained.preparation()).isEqualTo("400g each, drained");
	}

	@Test
	void marksOptionalIngredients() {
		for (String line : new String[] { "Parmesan, to serve (optional)", "Parmesan, to serve, optional",
				"Optional: Parmesan, to serve" }) {
			ParsedLine parsed = parser.parse(line);
			assertThat(parsed.optional()).as(line).isTrue();
			assertThat(parsed.name()).as(line).isEqualTo("Parmesan");
			assertThat(parsed.preparation()).as(line).isEqualTo("to serve");
		}
		assertThat(parser.parse("1 lime (optional)").optional()).isTrue();
		assertThat(parser.parse("1 lime").optional()).isFalse();
	}

	@Test
	void readsSectionHeadings() {
		ParsedLine sauce = parser.parse("For the sauce:");
		assertThat(sauce.isSection()).isTrue();
		assertThat(sauce.section()).isEqualTo("For the sauce");
		assertThat(parser.parse("Topping:").section()).isEqualTo("Topping");
		assertThat(parser.parse("2 eggs:").isSection()).isFalse();
	}

	@Test
	void ignoresBulletsAtTheStart() {
		assertThat(parser.parse("- 2 eggs").name()).isEqualTo("eggs");
		assertThat(parser.parse("• 100ml milk").unit()).isEqualTo("ml");
		assertThat(parser.parse("* 1 lemon").quantity()).isEqualByComparingTo("1");
	}

	@Test
	void keepsALineItCannotReadAndAsksForACheck() {
		for (String line : new String[] { "200g", "1/0 cup sugar", "2 tbsp", "½" }) {
			ParsedLine parsed = parser.parse(line);
			assertThat(parsed.rawText()).as(line).isEqualTo(line);
			assertThat(parsed.needsCheck()).as(line).isTrue();
			assertThat(parsed.isSection()).as(line).isFalse();
		}
	}

	@Test
	void trimsTheLineButKeepsItAsTyped() {
		ParsedLine parsed = parser.parse("   2 Eggs  ");
		assertThat(parsed.rawText()).isEqualTo("2 Eggs");
		assertThat(parsed.name()).isEqualTo("Eggs");
	}
}
