package uk.recipes.importing;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import uk.recipes.ingredient.IngredientLineParser;
import uk.recipes.ingredient.ParsedLine;

/**
 * Sorts pasted recipe text into a name, ingredients and method with fixed rules, no AI. Headings such
 * as "Ingredients" and "Method" decide where lines go. Without them, short lines and lines with an
 * amount are ingredients, and from the first sentence-like or numbered line on, lines are steps.
 */
@Component
class TextSorter {

	private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
	private static final Pattern INGREDIENTS_HEADING = Pattern
		.compile("^(?:the\\s+)?(?:ingredients|you(?:'|’)ll need|you will need|what you(?:'|’)ll need|what you need)\\s*:?$", FLAGS);
	private static final Pattern METHOD_HEADING = Pattern
		.compile("^(?:the\\s+)?(?:method|directions|instructions|steps|preparation|how to make(?: it)?)\\s*:?$", FLAGS);
	private static final Pattern SERVES = Pattern
		.compile("^(?:serves|servings|makes|yield|portions)\\s*:?\\s*(\\d{1,3})\\b.*$|^(\\d{1,3})\\s+(?:servings|portions)\\b.*$", FLAGS);
	private static final Pattern TIME = Pattern
		.compile("^(prep(?:aration)?|cook(?:ing)?|total)(?:\\s+time)?\\s*:?\\s*(.+)$", FLAGS);
	private static final Pattern NUMBERED = Pattern.compile("^(?:step\\s*)?\\d{1,2}\\s*[.):]\\s+\\S", FLAGS);
	private static final int TITLE_MAX = 120;

	private enum Mode {
		UNKNOWN, INGREDIENTS, STEPS
	}

	private final IngredientLineParser parser;

	TextSorter(IngredientLineParser parser) {
		this.parser = parser;
	}

	ExtractedRecipe sort(String text) {
		String title = null;
		Integer servings = null;
		Integer prep = null;
		Integer cook = null;
		Integer total = null;
		List<String> ingredients = new ArrayList<>();
		List<String> steps = new ArrayList<>();
		Mode mode = Mode.UNKNOWN;
		boolean headed = false;

		for (String raw : text.split("\\R")) {
			String line = raw.replace('\u00a0', ' ').strip();
			if (line.isEmpty()) {
				continue;
			}
			if (INGREDIENTS_HEADING.matcher(line).matches()) {
				mode = Mode.INGREDIENTS;
				headed = true;
				continue;
			}
			if (METHOD_HEADING.matcher(line).matches()) {
				mode = Mode.STEPS;
				headed = true;
				continue;
			}
			if (mode != Mode.STEPS) {
				Matcher serves = SERVES.matcher(line);
				if (servings == null && serves.matches()) {
					servings = Integer.valueOf(serves.group(1) != null ? serves.group(1) : serves.group(2));
					continue;
				}
				Matcher time = TIME.matcher(line);
				if (time.matches()) {
					Integer minutes = RecipeExtractor.minutes(time.group(2));
					if (minutes != null) {
						switch (Character.toLowerCase(time.group(1).charAt(0))) {
							case 'p' -> prep = minutes;
							case 'c' -> cook = minutes;
							default -> total = minutes;
						}
						continue;
					}
				}
			}
			if (title == null && mode == Mode.UNKNOWN && ingredients.isEmpty() && steps.isEmpty()
					&& !looksLikeIngredient(line) && !looksLikeStep(line) && line.length() <= TITLE_MAX) {
				title = line;
				continue;
			}
			switch (mode) {
				case INGREDIENTS -> ingredients.add(line);
				case STEPS -> steps.add(line);
				case UNKNOWN -> {
					if (!headed && looksLikeStep(line)) {
						mode = Mode.STEPS;
						steps.add(line);
					}
					else {
						ingredients.add(line);
					}
				}
			}
		}
		if (prep == null && cook == null) {
			cook = total;
		}
		return new ExtractedRecipe(title, null, servings, prep, cook, ingredients, steps);
	}

	private boolean looksLikeIngredient(String line) {
		ParsedLine parsed = parser.parse(line);
		return parsed.quantity() != null || parsed.isSection() || line.matches("^[-•*–·]\\s+.*");
	}

	private static boolean looksLikeStep(String line) {
		if (NUMBERED.matcher(line).find()) {
			return true;
		}
		int words = line.split("\\s+").length;
		return line.length() > 80 || (words >= 3 && line.endsWith(".")) || words > 12;
	}
}
