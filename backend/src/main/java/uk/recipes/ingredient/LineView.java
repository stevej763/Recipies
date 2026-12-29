package uk.recipes.ingredient;

import io.swagger.v3.oas.annotations.media.Schema;

/** A parsed line as the API returns it. Amounts are plain numbers, e.g. 0.5 for ½. */
public record LineView(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String text,
		@Schema(description = "Set only on a heading line such as \"For the sauce:\"") String section,
		Double quantity,
		Double quantityMax,
		@Schema(description = "Normalised: g, kg, ml, l, tsp, tbsp, cup, oz, lb, fl oz, tin, pack, clove, pinch and other counted units") String unit,
		String name,
		String preparation,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean optional,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean needsCheck) {

	static LineView of(ParsedLine line) {
		return new LineView(line.rawText(), line.section(),
				line.quantity() == null ? null : line.quantity().doubleValue(),
				line.quantityMax() == null ? null : line.quantityMax().doubleValue(), line.unit(), line.name(),
				line.preparation(), line.optional(), line.needsCheck());
	}
}
