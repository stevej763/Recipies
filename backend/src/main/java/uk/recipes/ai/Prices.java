package uk.recipes.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

import uk.recipes.ai.IdeasService.Usage;

/**
 * List prices in US dollars per million tokens, from https://platform.claude.com/docs/en/about-claude/pricing
 * (checked 30 December 2026). A model not listed is costed at Claude Fable 5.2's price, the highest of the
 * current models, so the monthly limit errs towards stopping early.
 */
final class Prices {

	private record Rate(double input, double output, double cacheReadShare) {
	}

	private static final Map<String, Rate> RATES = Map.of(
			"claude-opus-5-6", new Rate(4, 20, 0.05),
			"claude-opus-5-5", new Rate(4, 20, 0.05),
			"claude-sonnet-5-6", new Rate(2, 10, 0.05),
			"claude-sonnet-5-5", new Rate(2, 10, 0.05),
			"claude-sonnet-5", new Rate(2, 10, 0.10),
			"claude-haiku-5-5", new Rate(0.10, 0.50, 0.10));

	private static final Rate UNKNOWN = new Rate(8, 40, 0.10);

	/** $10 per 1,000 searches. */
	private static final double PER_SEARCH = 0.01;

	/** Writing to the five-minute cache costs 1.25 times the input price. */
	private static final double CACHE_WRITE = 1.25;

	private Prices() {
	}

	static BigDecimal cost(Usage usage) {
		Rate rate = usage.model() == null ? UNKNOWN : RATES.getOrDefault(usage.model(), UNKNOWN);
		double dollars = (usage.inputTokens() * rate.input() + usage.cacheWriteTokens() * rate.input() * CACHE_WRITE
				+ usage.cacheReadTokens() * rate.input() * rate.cacheReadShare() + usage.outputTokens() * rate.output())
				/ 1_000_000 + usage.searches() * PER_SEARCH;
		return BigDecimal.valueOf(dollars).setScale(6, RoundingMode.HALF_UP);
	}
}
