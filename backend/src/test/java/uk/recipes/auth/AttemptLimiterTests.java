package uk.recipes.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import uk.recipes.web.TooManyAttemptsException;

class AttemptLimiterTests {

	static class MovableClock extends Clock {
		Instant now = Instant.parse("2026-12-29T10:00:00Z");

		@Override
		public Instant instant() {
			return now;
		}

		@Override
		public java.time.ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}
	}

	MovableClock clock = new MovableClock();
	AttemptLimiter limiter = new AttemptLimiter(3, Duration.ofMinutes(15), clock);

	@Test
	void blocksAfterTheLimitAndFreesUpAsFailuresAge() {
		for (int i = 0; i < 3; i++) {
			assertThatCode(() -> limiter.check("k")).doesNotThrowAnyException();
			limiter.recordFailure("k");
			clock.now = clock.now.plusSeconds(60);
		}
		assertThatThrownBy(() -> limiter.check("k")).isInstanceOf(TooManyAttemptsException.class)
			.satisfies(e -> org.assertj.core.api.Assertions
				.assertThat(((TooManyAttemptsException) e).retryAfter()).isEqualTo(Duration.ofMinutes(12)));

		clock.now = clock.now.plus(Duration.ofMinutes(12));
		assertThatCode(() -> limiter.check("k")).doesNotThrowAnyException();
	}

	@Test
	void keysAreSeparateAndResetClears() {
		for (int i = 0; i < 3; i++) {
			limiter.recordFailure("a");
		}
		assertThatCode(() -> limiter.check("b")).doesNotThrowAnyException();
		limiter.reset("a");
		assertThatCode(() -> limiter.check("a")).doesNotThrowAnyException();
	}
}
