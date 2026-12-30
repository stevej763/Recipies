package uk.recipes.shopping;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Which shop an ingredient is usually bought at. Each purchase scores {@code 0.5 ^ (days since / 90)}, so it
 * counts half as much every 90 days; the shop with the highest total wins, and a tie goes to the shop
 * bought at most recently. A shop the household pinned always wins.
 */
public final class ShopScores {

	static final double HALF_LIFE_DAYS = 90;
	static final int RECENT = 5;
	private static final double SAME = 1e-9;

	public record Purchase(UUID shopId, String shopName, Instant at) {
	}

	public record Pin(UUID shopId, String shopName) {
	}

	/** The shop to use, and a reason to show, such as "Lidl, 3 of your last 4 times". */
	public record Suggestion(UUID shopId, String shopName, boolean pinned, String reason) {
	}

	private ShopScores() {
	}

	static double score(List<Purchase> purchases, Instant now) {
		return purchases.stream().mapToDouble(p -> weight(p, now)).sum();
	}

	private static double weight(Purchase purchase, Instant now) {
		double days = Math.max(0, Duration.between(purchase.at(), now).toSeconds() / 86_400.0);
		return Math.pow(0.5, days / HALF_LIFE_DAYS);
	}

	public static Optional<Suggestion> best(List<Purchase> purchases, Pin pin, Instant now) {
		if (pin != null) {
			return Optional.of(new Suggestion(pin.shopId(), pin.shopName(), true, pin.shopName() + ", because you pinned it"));
		}
		if (purchases.isEmpty()) {
			return Optional.empty();
		}
		record Tally(UUID shopId, String name, double score, Instant latest) {
		}
		Map<UUID, Tally> tallies = new LinkedHashMap<>();
		for (Purchase p : purchases) {
			tallies.merge(p.shopId(), new Tally(p.shopId(), p.shopName(), weight(p, now), p.at()),
					(a, b) -> new Tally(a.shopId(), a.name(), a.score() + b.score(),
							a.latest().isAfter(b.latest()) ? a.latest() : b.latest()));
		}
		Tally winner = tallies.values().stream().reduce((a, b) -> {
			if (Math.abs(a.score() - b.score()) > SAME) {
				return a.score() > b.score() ? a : b;
			}
			return b.latest().isAfter(a.latest()) ? b : a;
		}).orElseThrow();
		return Optional.of(new Suggestion(winner.shopId(), winner.name(), false, reason(purchases, winner.shopId(), winner.name())));
	}

	/** Counts the last five purchases, or every purchase if the winner isn't among the last five. */
	private static String reason(List<Purchase> purchases, UUID shopId, String name) {
		List<Purchase> newest = purchases.stream().sorted(Comparator.comparing(Purchase::at).reversed()).toList();
		int total = newest.size();
		int window = Math.min(total, RECENT);
		long here = newest.subList(0, window).stream().filter(p -> p.shopId().equals(shopId)).count();
		if (here == 0) {
			window = total;
			here = newest.stream().filter(p -> p.shopId().equals(shopId)).count();
		}
		String why;
		if (window == total) {
			if (total == 1) {
				why = "the one time you’ve bought it";
			}
			else if (here == total) {
				why = total == 2 ? "both times you’ve bought it" : "all " + total + " times you’ve bought it";
			}
			else {
				why = here + " of the " + total + " times you’ve bought it";
			}
		}
		else {
			why = here == window ? "all of your last " + window + " times" : here + " of your last " + window + " times";
		}
		return name + ", " + why;
	}
}
