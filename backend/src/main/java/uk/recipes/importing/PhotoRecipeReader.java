package uk.recipes.importing;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import uk.recipes.ai.IdeasService.PhotoReading;
import uk.recipes.ai.IdeasService.ReadLine;
import uk.recipes.importing.ImportApi.DraftLine;
import uk.recipes.ingredient.IngredientLineParser;
import uk.recipes.ingredient.ParsedLine;

/**
 * Turns what the AI read on a photo into a draft recipe, and marks the ingredient lines to check: every
 * fraction (readers often get them wrong while sure of themselves), every line the reader was unsure of,
 * and every amount that didn't parse or looks misread.
 */
@Component
class PhotoRecipeReader {

	/** ¼ ½ ¾ and the ⅐ to ⅞ block, or digits either side of a slash, such as 3/4 or a misread 11/4. */
	private static final Pattern FRACTION = Pattern.compile("[\\u00BC-\\u00BE\\u2150-\\u215E]|\\d\\s*/\\s*\\d");
	/** l, I, | or O where a 1 or 0 should start the line: "l red onion". */
	private static final Pattern LOOKALIKE_AMOUNT = Pattern.compile("^[lI|O]\\s+\\p{L}");
	/** Two numbers where an amount and its unit should be, as when g is read as 8: "25 8 (1 oz)". */
	private static final Pattern NUMBER_FOR_UNIT = Pattern.compile("^\\d+\\s+\\d+\\s*[(/]");
	/** A metric amount with its imperial one beside it: "100 g (3½ oz)", "900g/2 lb", "50 ml (2 fl oz)". */
	private static final Pattern BOTH_AMOUNTS = Pattern.compile(
			"(\\d+(?:\\.\\d+)?)\\s*(kg|g|ml)\\s*[(/]\\s*(\\d+(?:\\.\\d+)?)?\\s*([\\u00BC-\\u00BE])?\\s*(fl oz|oz|lb)\\b");
	private static final Pattern PORTIONS = Pattern.compile("^(?:serves|makes)\\s+(\\d+)", Pattern.CASE_INSENSITIVE);

	record PhotoRead(ExtractedRecipe recipe, List<DraftLine> lines, boolean readBadly) {
	}

	private final IngredientLineParser parser;

	PhotoRecipeReader(IngredientLineParser parser) {
		this.parser = parser;
	}

	/** With {@code withSteps} false, only the ingredients were marked, so the method is left for the user. */
	PhotoRead read(PhotoReading page, boolean withSteps) {
		Integer servings = page.servings();
		List<DraftLine> lines = new ArrayList<>();
		List<String> ingredients = new ArrayList<>();
		int unsure = 0;
		for (ReadLine line : page.ingredients()) {
			String text = line.text();
			// "Serves 4" is often set at the top of the ingredients.
			Matcher portions = PORTIONS.matcher(text);
			if (portions.find()) {
				if (servings == null) {
					servings = Integer.valueOf(portions.group(1));
				}
				continue;
			}
			boolean doubtful = line.unsure() || doubtful(text);
			if (doubtful) {
				unsure++;
			}
			ingredients.add(text);
			lines.add(new DraftLine(text, doubtful || FRACTION.matcher(text).find()));
		}
		List<String> steps = withSteps ? page.steps() : List.of();
		ExtractedRecipe recipe = new ExtractedRecipe(page.title(), null, servings, page.prepMinutes(),
				page.cookMinutes(), ingredients, steps);
		boolean readBadly = !page.isRecipe() || lines.isEmpty() || unsure * 2 >= lines.size();
		return new PhotoRead(recipe, lines, readBadly);
	}

	/** An amount that didn't parse or looks misread. A fraction alone doesn't count here. */
	private boolean doubtful(String text) {
		if (LOOKALIKE_AMOUNT.matcher(text).find() || NUMBER_FOR_UNIT.matcher(text).find()
				|| otherAlphabet(text) || amountsDisagree(text)) {
			return true;
		}
		ParsedLine parsed = parser.parse(text);
		if (parsed.isSection()) {
			return false;
		}
		// A measure with no number before it: the amount was probably lost, as readers do with ½.
		String first = text.strip().split("\\s+", 2)[0];
		return parsed.needsCheck() || (parsed.quantity() == null && IngredientLineParser.isMeasure(first));
	}

	/** A letter from another alphabet in an English recipe is a misread: "325 g (π1 oz)". */
	private static boolean otherAlphabet(String text) {
		return text.codePoints().anyMatch(c -> Character.isLetter(c)
				&& Character.UnicodeScript.of(c) != Character.UnicodeScript.LATIN);
	}

	/**
	 * A metric amount and its imperial one that are far apart, as when a small printed ½ is read as a 2:
	 * "100 g (32 oz)". Books round them, so only a big difference counts.
	 */
	static boolean amountsDisagree(String text) {
		Matcher m = BOTH_AMOUNTS.matcher(text);
		if (!m.find() || (m.group(3) == null && m.group(4) == null)) {
			return false;
		}
		double metric = Double.parseDouble(m.group(1)) * (m.group(2).equals("kg") ? 1000 : 1);
		double imperial = (m.group(3) == null ? 0 : Double.parseDouble(m.group(3)))
				+ (m.group(4) == null ? 0 : switch (m.group(4)) {
					case "¼" -> 0.25;
					case "½" -> 0.5;
					default -> 0.75;
				});
		boolean liquid = m.group(2).equals("ml");
		String unit = m.group(5);
		if (liquid != unit.equals("fl oz")) {
			return false; // grams beside fluid ounces: not a pair this can check
		}
		double asMetric = imperial * switch (unit) {
			case "lb" -> 453.6;
			case "fl oz" -> 28.41;
			default -> 28.35;
		};
		double ratio = metric / asMetric;
		return ratio < 0.65 || ratio > 1.5;
	}
}
