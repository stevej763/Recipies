package uk.recipes.shopping;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import uk.recipes.shopping.ShopScores.Purchase;
import uk.recipes.shopping.ShopScores.Suggestion;

/** The Tesco and Lidl example from the build plan, then the rules around it. */
class ShopScoresTests {

	private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");
	private static final UUID TESCO = UUID.randomUUID();
	private static final UUID LIDL = UUID.randomUUID();
	private static final UUID ALDI = UUID.randomUUID();

	private static Purchase at(UUID shop, int daysAgo) {
		String name = shop == TESCO ? "Tesco" : shop == LIDL ? "Lidl" : "Aldi";
		return new Purchase(shop, name, NOW.minus(Duration.ofDays(daysAgo)));
	}

	private static Suggestion best(Purchase... purchases) {
		return ShopScores.best(List.of(purchases), null, NOW).orElseThrow();
	}

	@Test
	void onePurchaseTodayBeatsTwoHalfAYearAgo() {
		Suggestion s = best(at(TESCO, 180), at(TESCO, 180), at(LIDL, 0));
		assertThat(s.shopId()).isEqualTo(LIDL);
		assertThat(s.pinned()).isFalse();
	}

	@Test
	void eachPurchaseHalvesEveryNinetyDays() {
		assertThat(ShopScores.score(List.of(at(TESCO, 0)), NOW)).isEqualTo(1.0);
		assertThat(ShopScores.score(List.of(at(TESCO, 90)), NOW)).isEqualTo(0.5, org.assertj.core.data.Offset.offset(1e-9));
		assertThat(ShopScores.score(List.of(at(TESCO, 180), at(TESCO, 180)), NOW))
			.isEqualTo(0.5, org.assertj.core.data.Offset.offset(1e-9));
	}

	@Test
	void aTieGoesToTheMostRecentPurchase() {
		// One at 90 days scores 0.5; two at 180 days score 0.5 too. Lidl's 90 days is the more recent.
		Suggestion s = best(at(TESCO, 180), at(TESCO, 180), at(LIDL, 90));
		assertThat(s.shopId()).isEqualTo(LIDL);
	}

	@Test
	void aPinAlwaysWins() {
		Suggestion s = ShopScores.best(List.of(at(TESCO, 0), at(TESCO, 1), at(TESCO, 2)),
				new ShopScores.Pin(ALDI, "Aldi"), NOW).orElseThrow();
		assertThat(s.shopId()).isEqualTo(ALDI);
		assertThat(s.pinned()).isTrue();
		assertThat(s.reason()).isEqualTo("Aldi, because you pinned it");
	}

	@Test
	void nothingBoughtAndNothingPinnedSuggestsNothing() {
		assertThat(ShopScores.best(List.of(), null, NOW)).isEmpty();
	}

	@Test
	void theReasonCountsTheLastFewTimes() {
		assertThat(best(at(LIDL, 1), at(TESCO, 5), at(LIDL, 10), at(LIDL, 20)).reason())
			.isEqualTo("Lidl, 3 of the 4 times you’ve bought it");
		assertThat(best(at(LIDL, 3)).reason()).isEqualTo("Lidl, the one time you’ve bought it");
		assertThat(best(at(LIDL, 3), at(LIDL, 9)).reason()).isEqualTo("Lidl, both times you’ve bought it");
		assertThat(best(at(LIDL, 3), at(LIDL, 9), at(LIDL, 12)).reason()).isEqualTo("Lidl, all 3 times you’ve bought it");
	}

	@Test
	void withALongHistoryTheReasonLooksAtTheLastFive() {
		List<Purchase> many = new ArrayList<>();
		many.add(at(LIDL, 1));
		many.add(at(LIDL, 2));
		many.add(at(LIDL, 3));
		many.add(at(TESCO, 4));
		many.add(at(LIDL, 5));
		for (int i = 0; i < 6; i++) {
			many.add(at(TESCO, 300 + i));
		}
		Suggestion s = ShopScores.best(many, null, NOW).orElseThrow();
		assertThat(s.shopId()).isEqualTo(LIDL);
		assertThat(s.reason()).isEqualTo("Lidl, 4 of your last 5 times");

		List<Purchase> allLidl = new ArrayList<>();
		for (int i = 0; i < 7; i++) {
			allLidl.add(at(LIDL, i));
		}
		assertThat(ShopScores.best(allLidl, null, NOW).orElseThrow().reason()).isEqualTo("Lidl, all of your last 5 times");
	}

	@Test
	void aWinnerMissingFromTheLastFiveIsExplainedByTheWholeHistory() {
		List<Purchase> purchases = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			purchases.add(at(LIDL, i));
		}
		for (int i = 0; i < 20; i++) {
			purchases.add(at(TESCO, 40));
		}
		Suggestion s = ShopScores.best(purchases, null, NOW).orElseThrow();
		assertThat(s.shopId()).isEqualTo(TESCO);
		assertThat(s.reason()).isEqualTo("Tesco, 20 of the 25 times you’ve bought it");
	}

	@Test
	void purchasesInTheFutureCountAsToday() {
		// A phone's clock can run a little ahead of the server's.
		Purchase ahead = new Purchase(LIDL, "Lidl", NOW.plus(Duration.ofMinutes(5)));
		assertThat(ShopScores.score(List.of(ahead), NOW)).isEqualTo(1.0);
	}
}
