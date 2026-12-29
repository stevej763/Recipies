package uk.recipes.auth;

import java.nio.charset.StandardCharsets;

import uk.recipes.web.ProblemException;

final class Passwords {

	static final int MIN_LENGTH = 12;
	/** bcrypt reads only the first 72 bytes, so longer passwords are refused rather than cut short. */
	static final int MAX_BYTES = 72;

	private Passwords() {
	}

	static void check(String field, String password) {
		if (password == null || password.codePointCount(0, password.length()) < MIN_LENGTH) {
			throw ProblemException.field(field, "Use at least " + MIN_LENGTH + " characters.");
		}
		if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
			throw ProblemException.field(field, "That password is too long. Use up to 72 letters and numbers.");
		}
	}
}
