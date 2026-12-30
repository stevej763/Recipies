package uk.recipes.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import uk.recipes.shopping.AmountTotals.Amount;

/** The four merge examples from the build plan, then the edges around them. */
class AmountTotalsTests {

	private static Amount a(String quantity, String unit) {
		return new Amount(quantity == null ? null : new BigDecimal(quantity), unit);
	}

	private static List<String> total(Amount... parts) {
		return AmountTotals.total(List.of(parts)).stream()
			.map(t -> t.quantity().stripTrailingZeros().toPlainString() + (t.unit() == null ? "" : " " + t.unit()))
			.toList();
	}

	@Test
	void gramsAndKilogramsAddUp() {
		assertThat(total(a("200", "g"), a("0.5", "kg"))).containsExactly("700 g");
	}

	@Test
	void spoonsAddToMillilitres() {
		assertThat(total(a("100", "ml"), a("2", "tbsp"))).containsExactly("130 ml");
	}

	@Test
	void aCountAndAWeightStaySeparate() {
		assertThat(total(a("1", null), a("100", "g"))).containsExactly("1", "100 g");
	}

	@Test
	void noAmountGivesWayToAnAmount() {
		assertThat(total(a(null, null), a("5", "g"))).containsExactly("5 g");
	}

	@Test
	void nothingButNoAmountsShowsNoAmount() {
		assertThat(total(a(null, null), a(null, null))).isEmpty();
	}

	@Test
	void theSameUnitKeepsItsOwnName() {
		assertThat(total(a("1", "tsp"), a("2", "tsp"))).containsExactly("3 tsp");
		assertThat(total(a("4", "clove"), a("3", "clove"))).containsExactly("7 clove");
		assertThat(total(a("1", "tin"), a("1", "tin"))).containsExactly("2 tin");
	}

	@Test
	void largeMetricTotalsMoveUpAUnit() {
		assertThat(total(a("600", "g"), a("0.5", "kg"))).containsExactly("1.1 kg");
		assertThat(total(a("800", "ml"), a("400", "ml"))).containsExactly("1.2 l");
	}

	@Test
	void weightAndVolumeAreNeverConverted() {
		assertThat(total(a("100", "g"), a("100", "ml"))).containsExactly("100 g", "100 ml");
	}

	@Test
	void unitsWithNoKnownSizeStayApart() {
		assertThat(total(a("1", "cup"), a("100", "ml"), a("1", "pinch"))).containsExactly("1 cup", "100 ml", "1 pinch");
	}

	@Test
	void imperialWeightsJoinMetricOnes() {
		assertThat(total(a("1", "lb"), a("100", "g"))).containsExactly("553.59 g");
	}
}
