package uk.recipes.auth;

import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import uk.recipes.web.ProblemException;

@Service
class AccountService {

	static final String EMAIL_TAKEN = "There’s already an account with that email. Sign in instead.";

	private final AppUserRepository users;
	private final HouseholdRepository households;
	private final HouseholdMemberRepository members;
	private final PasswordEncoder passwordEncoder;

	AccountService(AppUserRepository users, HouseholdRepository households, HouseholdMemberRepository members,
			PasswordEncoder passwordEncoder) {
		this.users = users;
		this.households = households;
		this.members = members;
		this.passwordEncoder = passwordEncoder;
	}

	/** Creates the user and their household together. */
	@Transactional
	AppUser signUp(String email, String password, String displayName) {
		String address = Emails.normalise(email);
		Passwords.check("password", password);
		if (users.existsByEmail(address)) {
			throw ProblemException.field("email", EMAIL_TAKEN);
		}
		String name = displayName == null || displayName.isBlank() ? null : displayName.strip();
		try {
			AppUser user = users.saveAndFlush(new AppUser(address, passwordEncoder.encode(password), name));
			Household household = households.save(new Household(name == null ? "Home" : name + "’s kitchen"));
			members.save(new HouseholdMember(household.getId(), user.getId(), "owner"));
			return user;
		}
		catch (DataIntegrityViolationException e) {
			// Two sign-ups with the same email at once: the unique index stops the second.
			throw ProblemException.field("email", EMAIL_TAKEN);
		}
	}

	@Transactional(readOnly = true)
	AppUser get(UUID userId) {
		return users.findById(userId).orElseThrow(() -> new ProblemException(HttpStatus.UNAUTHORIZED, "Sign in to carry on."));
	}

	/** Returns false if the current password is wrong. */
	@Transactional
	boolean changePassword(UUID userId, String currentPassword, String newPassword) {
		AppUser user = get(userId);
		if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
			return false;
		}
		Passwords.check("newPassword", newPassword);
		user.setPasswordHash(passwordEncoder.encode(newPassword));
		return true;
	}
}
