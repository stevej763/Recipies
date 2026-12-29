package uk.recipes.auth;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The person behind a request, kept in the server-side session. Controllers take it with
 * {@code @AuthenticationPrincipal SignedInUser user} and read the household from it, never from the request.
 *
 * <p>The username is the user's id, not their email, so the session index stays right if the email changes.
 */
public final class SignedInUser implements UserDetails, CredentialsContainer, Serializable {

	@Serial
	private static final long serialVersionUID = 1L;

	private final UUID userId;
	private final UUID householdId;
	private String passwordHash;

	SignedInUser(UUID userId, UUID householdId, String passwordHash) {
		this.userId = userId;
		this.householdId = householdId;
		this.passwordHash = passwordHash;
	}

	public UUID userId() {
		return userId;
	}

	public UUID householdId() {
		return householdId;
	}

	@Override
	public String getUsername() {
		return userId.toString();
	}

	@Override
	public String getPassword() {
		return passwordHash;
	}

	/** Called once sign-in succeeds, so the hash is never stored in the session. */
	@Override
	public void eraseCredentials() {
		passwordHash = null;
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return List.of();
	}
}
