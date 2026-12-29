package uk.recipes.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import uk.recipes.web.TooManyAttemptsException;

/**
 * Slows down guessing: after {@code max} failures for one key within {@code window}, further tries
 * are refused until the oldest failure ages out. Kept in memory, which suits one app instance.
 */
class AttemptLimiter {

	private final int max;
	private final Duration window;
	private final Clock clock;
	private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

	AttemptLimiter(int max, Duration window, Clock clock) {
		this.max = max;
		this.window = window;
		this.clock = clock;
	}

	/** Throws {@link TooManyAttemptsException} if this key has used up its tries. */
	void check(String key) {
		Deque<Instant> times = failures.get(key);
		if (times == null) {
			return;
		}
		synchronized (times) {
			prune(times);
			if (times.size() >= max) {
				Duration wait = Duration.between(clock.instant(), times.peekFirst().plus(window));
				throw new TooManyAttemptsException(wait.isNegative() ? Duration.ZERO : wait);
			}
		}
	}

	void recordFailure(String key) {
		Deque<Instant> times = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
		synchronized (times) {
			prune(times);
			times.addLast(clock.instant());
		}
	}

	void reset(String key) {
		failures.remove(key);
	}

	private void prune(Deque<Instant> times) {
		Instant cutoff = clock.instant().minus(window);
		while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
			times.removeFirst();
		}
	}
}
