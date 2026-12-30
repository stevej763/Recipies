package uk.recipes.shopping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Adds up the amounts on one shopping list row. Amounts add only within the same kind of unit: weights
 * to grams and volumes to millilitres (1 tsp = 5 ml, 1 tbsp = 15 ml). Weight and volume are never
 * converted into each other, and units with no fixed size (cup, tin, clove) add only to themselves.
 * Amounts with no quantity, such as "salt", give way to any that have one.
 */
final class AmountTotals {

	/** One amount, in the units the line parser gives. A null quantity means "some". A null unit is a count. */
	record Amount(BigDecimal quantity, String unit) {
	}

	private record Kind(String base, BigDecimal factor) {
	}

	private static final Map<String, Kind> SIZES = Map.of(
			"g", new Kind("g", BigDecimal.ONE),
			"kg", new Kind("g", new BigDecimal("1000")),
			"oz", new Kind("g", new BigDecimal("28.3495")),
			"lb", new Kind("g", new BigDecimal("453.592")),
			"ml", new Kind("ml", BigDecimal.ONE),
			"l", new Kind("ml", new BigDecimal("1000")),
			"tsp", new Kind("ml", new BigDecimal("5")),
			"tbsp", new Kind("ml", new BigDecimal("15")),
			"fl oz", new Kind("ml", new BigDecimal("28.4131")));

	private static final Map<String, String> BIGGER = Map.of("g", "kg", "ml", "l");
	private static final BigDecimal THOUSAND = new BigDecimal("1000");

	private AmountTotals() {
	}

	private static final class Group {
		final Set<String> units = new LinkedHashSet<>();
		BigDecimal inOwnUnit = BigDecimal.ZERO;
		BigDecimal inBase = BigDecimal.ZERO;
	}

	static List<Amount> total(List<Amount> parts) {
		Map<String, Group> groups = new LinkedHashMap<>();
		for (Amount part : parts) {
			if (part.quantity() == null) {
				continue;
			}
			String unit = part.unit();
			Kind kind = unit == null ? null : SIZES.get(unit);
			String key = kind != null ? "kind:" + kind.base() : "unit:" + (unit == null ? "" : unit);
			Group group = groups.computeIfAbsent(key, k -> new Group());
			group.units.add(unit == null ? "" : unit);
			group.inOwnUnit = group.inOwnUnit.add(part.quantity());
			if (kind != null) {
				group.inBase = group.inBase.add(part.quantity().multiply(kind.factor()));
			}
		}
		List<Amount> totals = new ArrayList<>();
		groups.forEach((key, group) -> {
			if (group.units.size() == 1) {
				String unit = group.units.iterator().next();
				totals.add(tidy(group.inOwnUnit, unit.isEmpty() ? null : unit));
			}
			else {
				totals.add(tidy(group.inBase, key.substring("kind:".length())));
			}
		});
		return totals;
	}

	/** Grams and millilitres of a thousand or more show as kilograms and litres. */
	private static Amount tidy(BigDecimal quantity, String unit) {
		if (unit != null && BIGGER.containsKey(unit) && quantity.compareTo(THOUSAND) >= 0) {
			quantity = quantity.divide(THOUSAND);
			unit = BIGGER.get(unit);
		}
		return new Amount(quantity.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros(), unit);
	}
}
