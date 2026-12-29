package uk.recipes.web;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * An error the API reports as application/problem+json. {@code errors} maps a request field to a
 * message the app can show beside that field.
 */
public class ProblemException extends RuntimeException {

	private final HttpStatus status;
	private final Map<String, String> errors;
	private final Map<String, Object> properties = new LinkedHashMap<>();

	public ProblemException(HttpStatus status, String detail) {
		this(status, detail, Map.of());
	}

	public ProblemException(HttpStatus status, String detail, Map<String, String> errors) {
		super(detail);
		this.status = status;
		this.errors = Map.copyOf(errors);
	}

	public static ProblemException field(String field, String message) {
		return new ProblemException(HttpStatus.BAD_REQUEST, "Check the highlighted fields.", Map.of(field, message));
	}

	public static ProblemException notFound() {
		return new ProblemException(HttpStatus.NOT_FOUND, "Not found.");
	}

	/** Adds a property to the problem body, e.g. {@code "pasteInstead": true}. */
	public ProblemException with(String name, Object value) {
		properties.put(name, value);
		return this;
	}

	public Map<String, Object> properties() {
		return properties;
	}

	public HttpStatus status() {
		return status;
	}

	public Map<String, String> errors() {
		return errors;
	}
}
