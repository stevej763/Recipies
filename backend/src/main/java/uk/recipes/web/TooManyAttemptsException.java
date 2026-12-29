package uk.recipes.web;

import java.time.Duration;

import org.springframework.http.HttpStatus;

public class TooManyAttemptsException extends ProblemException {

	private final Duration retryAfter;

	public TooManyAttemptsException(Duration retryAfter) {
		super(HttpStatus.TOO_MANY_REQUESTS, "Too many tries. Wait a few minutes and try again.");
		this.retryAfter = retryAfter;
	}

	public Duration retryAfter() {
		return retryAfter;
	}
}
