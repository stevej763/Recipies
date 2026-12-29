package uk.recipes.auth;

final class Emails {

	private Emails() {
	}

	/** Trims spaces. Case is left as typed for display; lookups compare lower(email). */
	static String normalise(String email) {
		return email == null ? "" : email.strip();
	}
}
