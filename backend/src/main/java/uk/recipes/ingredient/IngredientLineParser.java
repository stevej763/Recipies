package uk.recipes.ingredient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/**
 * Reads an ingredient line such as "2 x 400g tins chopped tomatoes, drained" into amount, unit, name and
 * preparation, using fixed rules and no AI. Amounts can be whole, decimal, fractions (1/2, ½, 1 1/2) or
 * ranges (2-3, 2 to 3). UK dual amounts such as "200g/7oz" keep the first.
 */
@Component
public class IngredientLineParser {

	private static final Map<String, String> UNITS = new LinkedHashMap<>();

	static {
		unit("g", "g", "gr", "gram", "grams", "gramme", "grammes");
		unit("kg", "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms");
		unit("ml", "ml", "mls", "millilitre", "millilitres", "milliliter", "milliliters");
		unit("l", "l", "litre", "litres", "liter", "liters", "ltr");
		unit("tsp", "tsp", "tsps", "teaspoon", "teaspoons");
		unit("tbsp", "tbsp", "tbsps", "tbs", "tablespoon", "tablespoons");
		unit("cup", "cup", "cups");
		unit("oz", "oz", "ounce", "ounces");
		unit("lb", "lb", "lbs", "pound", "pounds");
		unit("fl oz", "floz");
		unit("tin", "tin", "tins", "can", "cans");
		unit("pack", "pack", "packs", "packet", "packets");
		for (String counted : List.of("pinch", "clove", "bunch", "handful", "slice", "sprig", "stick", "stalk", "jar",
				"bag", "block", "knob", "rasher", "sheet", "dash", "pot", "tub", "carton", "bottle", "punnet")) {
			String plural = counted.endsWith("ch") || counted.endsWith("sh") ? counted + "es" : counted + "s";
			unit(counted, counted, plural);
		}
	}

	private static void unit(String normal, String... spellings) {
		for (String spelling : spellings) {
			UNITS.put(spelling, normal);
		}
	}

	private static final String FRACTION_CHARS = "½⅓⅔¼¾⅕⅖⅗⅘⅙⅚⅛⅜⅝⅞";
	private static final Map<Character, BigDecimal[]> FRACTIONS = Map.ofEntries(
			Map.entry('½', fraction(1, 2)), Map.entry('⅓', fraction(1, 3)), Map.entry('⅔', fraction(2, 3)),
			Map.entry('¼', fraction(1, 4)), Map.entry('¾', fraction(3, 4)), Map.entry('⅕', fraction(1, 5)),
			Map.entry('⅖', fraction(2, 5)), Map.entry('⅗', fraction(3, 5)), Map.entry('⅘', fraction(4, 5)),
			Map.entry('⅙', fraction(1, 6)), Map.entry('⅚', fraction(5, 6)), Map.entry('⅛', fraction(1, 8)),
			Map.entry('⅜', fraction(3, 8)), Map.entry('⅝', fraction(5, 8)), Map.entry('⅞', fraction(7, 8)));

	private static BigDecimal[] fraction(int top, int bottom) {
		return new BigDecimal[] { BigDecimal.valueOf(top), BigDecimal.valueOf(bottom) };
	}

	/** Whole, mixed ("1 1/2", "1½"), fraction ("1/2", "½") or decimal. Longest forms first. */
	private static final String NUMBER = "(?:\\d+\\s+\\d+\\s*[/⁄]\\s*\\d+|\\d+\\s*[/⁄]\\s*\\d+|\\d*\\.\\d+|\\d+\\s*["
			+ FRACTION_CHARS + "]|\\d+|[" + FRACTION_CHARS + "])";

	/** Any spelling of a unit, longest first, not followed by another letter ("1 large" is not litres). */
	private static final String UNIT = "(?:fl\\.?\\s*oz|" + UNITS.keySet().stream()
		.filter(s -> !s.equals("floz"))
		.sorted(Comparator.comparingInt(String::length).reversed())
		.collect(Collectors.joining("|")) + ")(?!\\p{L})\\.?";

	private static final String CONTAINER = "(?:tins?|cans?|packs?|packets?|jars?|bags?|blocks?|pots?|tubs?|cartons?|bottles?)(?!\\p{L})";

	private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
	private static final Pattern BULLET = Pattern.compile("^[-•*–·]\\s+");
	private static final Pattern OPTIONAL_PREFIX = Pattern.compile("^optional\\s*:?\\s+", FLAGS);
	private static final Pattern OPTIONAL_BRACKETS = Pattern.compile("\\(\\s*optional\\s*\\)", FLAGS);
	private static final Pattern OPTIONAL_SUFFIX = Pattern.compile(",\\s*optional\\s*$", FLAGS);
	private static final Pattern AMOUNT = Pattern.compile("^(" + NUMBER + ")(?:\\s*(?:-|–|—|to)\\s*(" + NUMBER + "))?", FLAGS);
	private static final Pattern ARTICLE_UNIT = Pattern.compile("^an?\\s+(" + UNIT + ")(?:\\s+of)?(?=\\s)", FLAGS);
	private static final Pattern SIZED_CONTAINER = Pattern
		.compile("^\\s*[x×]?\\s*(" + NUMBER + ")\\s*(" + UNIT + ")\\s+(" + CONTAINER + ")(?:\\s+of)?", FLAGS);
	private static final Pattern UNIT_AFTER = Pattern.compile("^\\s*(" + UNIT + ")", FLAGS);
	/** The imperial half of "200g/7oz" or "600g/1lb 5oz". Pints only appear here, so they aren't a unit. */
	private static final Pattern SECOND_AMOUNT = Pattern
		.compile("^\\s*/\\s*(?:" + NUMBER + "\\s*(?:" + UNIT + "|pints?(?!\\p{L}))\\s*)+", FLAGS);
	private static final Pattern OF = Pattern.compile("^\\s*of\\s+", FLAGS);
	private static final Pattern TRAILING_BRACKETS = Pattern.compile("\\s*\\(([^()]*)\\)\\s*$");

	public List<ParsedLine> parseAll(List<String> lines) {
		List<ParsedLine> parsed = new ArrayList<>();
		for (String line : lines) {
			if (line != null && !line.isBlank()) {
				parsed.add(parse(line));
			}
		}
		return parsed;
	}

	public ParsedLine parse(String line) {
		String raw = line.strip();
		String text = BULLET.matcher(raw).replaceFirst("");

		if (text.endsWith(":") && !startsWithNumber(text) && text.length() <= 80) {
			return ParsedLine.heading(raw, text.substring(0, text.length() - 1).strip());
		}

		boolean optional = false;
		for (Pattern p : List.of(OPTIONAL_PREFIX, OPTIONAL_BRACKETS, OPTIONAL_SUFFIX)) {
			Matcher m = p.matcher(text);
			if (m.find()) {
				optional = true;
				text = (text.substring(0, m.start()) + text.substring(m.end())).strip();
			}
		}

		BigDecimal quantity = null;
		BigDecimal quantityMax = null;
		String unit = null;
		List<String> preparation = new ArrayList<>();
		String rest = text;

		Matcher amount = AMOUNT.matcher(rest);
		Matcher article = ARTICLE_UNIT.matcher(rest);
		if (amount.find()) {
			quantity = number(amount.group(1));
			if (amount.group(2) != null) {
				quantityMax = number(amount.group(2));
				if (quantityMax == null) {
					return ParsedLine.unreadable(raw, optional);
				}
			}
			if (quantity == null) {
				return ParsedLine.unreadable(raw, optional);
			}
			rest = rest.substring(amount.end());

			Matcher sized = SIZED_CONTAINER.matcher(rest);
			Matcher unitAfter = UNIT_AFTER.matcher(rest);
			if (sized.find()) {
				unit = unitOf(sized.group(3));
				preparation.add(sized.group(1).replaceAll("\\s+", "") + unitOf(sized.group(2)) + " each");
				rest = rest.substring(sized.end());
			}
			else if (unitAfter.find()) {
				unit = unitOf(unitAfter.group(1));
				rest = rest.substring(unitAfter.end());
				Matcher second = SECOND_AMOUNT.matcher(rest);
				if (second.find()) {
					rest = rest.substring(second.end());
				}
			}
		}
		else if (article.find()) {
			quantity = BigDecimal.ONE;
			unit = unitOf(article.group(1));
			rest = rest.substring(article.end());
		}

		if (quantity != null) {
			rest = OF.matcher(rest).replaceFirst("");
		}
		rest = rest.strip();

		Matcher brackets = TRAILING_BRACKETS.matcher(rest);
		String bracketed = null;
		if (brackets.find()) {
			bracketed = brackets.group(1).strip();
			rest = rest.substring(0, brackets.start());
		}
		String name = rest;
		int comma = rest.indexOf(',');
		if (comma >= 0) {
			name = rest.substring(0, comma);
			String after = tidy(rest.substring(comma + 1));
			if (!after.isEmpty()) {
				preparation.add(after);
			}
		}
		if (bracketed != null && !bracketed.isEmpty()) {
			preparation.add(bracketed);
		}
		name = tidy(name);

		if (name.isEmpty() || startsWithNumber(name)) {
			return ParsedLine.unreadable(raw, optional);
		}
		return new ParsedLine(raw, null, quantity, quantityMax, unit, name,
				preparation.isEmpty() ? null : String.join(", ", preparation), optional, false);
	}

	private static boolean startsWithNumber(String text) {
		return !text.isEmpty() && (Character.isDigit(text.charAt(0)) || FRACTION_CHARS.indexOf(text.charAt(0)) >= 0);
	}

	private static String tidy(String text) {
		return text.strip().replaceAll("[\\s,;:.]+$", "").strip();
	}

	private static final Set<String> MEASURES = Set.of("g", "kg", "ml", "l", "tsp", "tbsp", "cup", "oz", "lb", "fl oz");

	/** A unit that is always measured, such as tsp or g, rather than one like "pinch" that can stand alone. */
	public static boolean isMeasure(String word) {
		String unit = unitOf(word);
		return unit != null && MEASURES.contains(unit);
	}

	private static String unitOf(String spelling) {
		String key = spelling.toLowerCase(Locale.ROOT).replaceAll("[\\s.]", "");
		return UNITS.get(key);
	}

	/** The value of one amount, or null if it can't be right, such as 1/0. */
	static BigDecimal number(String text) {
		String s = text.strip().replace('⁄', '/');
		char last = s.charAt(s.length() - 1);
		if (FRACTIONS.containsKey(last)) {
			BigDecimal[] f = FRACTIONS.get(last);
			String whole = s.substring(0, s.length() - 1).strip();
			BigDecimal value = f[0].divide(f[1], 4, RoundingMode.HALF_UP);
			return whole.isEmpty() ? value : new BigDecimal(whole).add(value);
		}
		if (s.contains("/")) {
			String[] parts = s.split("\\s+(?=\\d+\\s*/)|\\s*/\\s*");
			BigDecimal whole = BigDecimal.ZERO;
			int i = 0;
			if (parts.length == 3) {
				whole = new BigDecimal(parts[0]);
				i = 1;
			}
			BigDecimal top = new BigDecimal(parts[i]);
			BigDecimal bottom = new BigDecimal(parts[i + 1]);
			if (bottom.signum() == 0) {
				return null;
			}
			return whole.add(top.divide(bottom, 4, RoundingMode.HALF_UP));
		}
		return new BigDecimal(s.startsWith(".") ? "0" + s : s);
	}
}
