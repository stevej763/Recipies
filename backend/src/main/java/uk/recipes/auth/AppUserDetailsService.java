package uk.recipes.auth;

import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Looks a user up by the email typed at sign-in. */
@Service
class AppUserDetailsService implements UserDetailsService {

	private final AppUserRepository users;

	AppUserDetailsService(AppUserRepository users) {
		this.users = users;
	}

	@Override
	public SignedInUser loadUserByUsername(String email) {
		AppUser user = users.findByEmail(Emails.normalise(email))
				.orElseThrow(() -> new UsernameNotFoundException("No such user"));
		var householdId = users.findHouseholdId(user.getId())
				.orElseThrow(() -> new IllegalStateException("User " + user.getId() + " has no household"));
		return new SignedInUser(user.getId(), householdId, user.getPasswordHash());
	}
}
