package uk.recipes.ai;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import uk.recipes.ai.IdeasService.Answer;
import uk.recipes.ai.IdeasService.Outcome;
import uk.recipes.ai.IdeasService.Usage;
import uk.recipes.web.ProblemException;

/**
 * Runs each AI call: refuses it with no key or once this month's spending reaches the limit, and records
 * its tokens, searches and cost in ai_call whatever happens. The limit covers every household, because
 * every call is paid from the one key. Months are calendar months in UTC.
 */
@Service
public class AiCalls {

	private static final Logger log = LoggerFactory.getLogger(AiCalls.class);

	/** Why there is no answer. */
	public enum Reason {
		/** No API key is set. */
		OFF,
		/** This month's spending has reached the limit. */
		LIMIT,
		/** A refusal, an answer in the wrong shape, or an error. Everything without AI still works. */
		NO_ANSWER
	}

	public static class Unavailable extends RuntimeException {

		private final Reason reason;

		Unavailable(Reason reason) {
			super(reason.name());
			this.reason = reason;
		}

		public Reason reason() {
			return reason;
		}
	}

	/** Whether AI can be used now, and when the limit resets. */
	public record Status(boolean on, boolean limitReached, LocalDate resetsOn) {
	}

	private final IdeasService ideas;
	private final JdbcClient jdbc;
	private final Clock clock;
	private final BigDecimal monthlyLimit;

	AiCalls(IdeasService ideas, JdbcClient jdbc, Clock clock,
			@Value("${recipes.ai.monthly-limit-usd:5}") BigDecimal monthlyLimit) {
		this.ideas = ideas;
		this.jdbc = jdbc;
		this.clock = clock;
		this.monthlyLimit = monthlyLimit;
	}

	public Status status() {
		LocalDate start = monthStart();
		return new Status(ideas.isOn(), ideas.isOn() && spentSince(start).compareTo(monthlyLimit) >= 0,
				start.plusMonths(1));
	}

	/** Throws {@link Unavailable} unless a call could be made now. */
	public void check() {
		Status status = status();
		if (!status.on()) {
			throw new Unavailable(Reason.OFF);
		}
		if (status.limitReached()) {
			throw new Unavailable(Reason.LIMIT);
		}
	}

	/** Makes the call if allowed, records it, and returns its answer. Throws {@link Unavailable} otherwise. */
	public <T> T run(UUID householdId, String purpose, Supplier<Answer<T>> call) {
		check();
		Answer<T> answer;
		try {
			answer = call.get();
		}
		catch (RuntimeException e) {
			log.warn("AI call for {} failed: {}", purpose, e.toString());
			answer = Answer.not(Outcome.FAILED, Usage.NONE);
		}
		Usage usage = answer.usage() == null ? Usage.NONE : answer.usage();
		BigDecimal cost = Prices.cost(usage);
		jdbc.sql("""
				insert into ai_call (id, household_id, purpose, model, input_tokens, output_tokens, cache_write_tokens,
				  cache_read_tokens, searches, cost_usd, status, created_at)
				values (:id, :household, :purpose, :model, :input, :output, :cacheWrite, :cacheRead, :searches, :cost,
				  :status, :now)""")
			.param("id", UUID.randomUUID())
			.param("household", householdId)
			.param("purpose", purpose)
			.param("model", usage.model())
			.param("input", usage.inputTokens())
			.param("output", usage.outputTokens())
			.param("cacheWrite", usage.cacheWriteTokens())
			.param("cacheRead", usage.cacheReadTokens())
			.param("searches", usage.searches())
			.param("cost", cost)
			.param("status", answer.outcome().name().toLowerCase())
			.param("now", Timestamp.from(clock.instant()))
			.update();
		if (answer.outcome() != Outcome.OK) {
			log.info("AI call for {} gave no answer: {} (${})", purpose, answer.outcome(), cost);
			throw new Unavailable(Reason.NO_ANSWER);
		}
		return answer.value();
	}

	/**
	 * The problem to report when there is no answer: 409 with {@code "aiOff"} or {@code "aiLimit"} when AI
	 * couldn't be asked, and 503 with {@code noAnswer} when it was asked and gave nothing usable.
	 */
	public ProblemException problem(Unavailable e, String noAnswer) {
		return switch (e.reason()) {
			case OFF -> new ProblemException(HttpStatus.CONFLICT, "AI isn’t switched on.").with("aiOff", true);
			case LIMIT -> new ProblemException(HttpStatus.CONFLICT, "This month’s AI allowance has been used up. It starts again on "
					+ status().resetsOn().format(DateTimeFormatter.ofPattern("d MMMM", Locale.UK)) + ".")
				.with("aiLimit", true);
			case NO_ANSWER -> new ProblemException(HttpStatus.SERVICE_UNAVAILABLE, noAnswer);
		};
	}

	private LocalDate monthStart() {
		return LocalDate.now(clock.withZone(ZoneOffset.UTC)).withDayOfMonth(1);
	}

	private BigDecimal spentSince(LocalDate start) {
		return jdbc.sql("select coalesce(sum(cost_usd), 0) from ai_call where created_at >= :start")
			.param("start", Timestamp.from(start.atStartOfDay().toInstant(ZoneOffset.UTC)))
			.query(BigDecimal.class)
			.single();
	}
}
