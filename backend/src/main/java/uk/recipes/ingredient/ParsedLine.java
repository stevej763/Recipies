package uk.recipes.ingredient;

import java.math.BigDecimal;

/**
 * One ingredient line, read with fixed rules. {@code rawText} is always kept exactly as typed (trimmed).
 *
 * <p>A heading such as "For the sauce:" has only {@code section} set. A line the rules can't read has
 * {@code needsCheck} set and no parsed parts, so it is saved and shown as typed.
 */
public record ParsedLine(String rawText, String section, BigDecimal quantity, BigDecimal quantityMax, String unit,
		String name, String preparation, boolean optional, boolean needsCheck) {

	public boolean isSection() {
		return section != null;
	}

	static ParsedLine heading(String rawText, String section) {
		return new ParsedLine(rawText, section, null, null, null, null, null, false, false);
	}

	static ParsedLine unreadable(String rawText, boolean optional) {
		return new ParsedLine(rawText, null, null, null, null, null, null, optional, true);
	}
}
