package uk.recipes.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import uk.recipes.web.AttemptLimiter;
import uk.recipes.web.ProblemException;

@RestController
class AuthController {

	static final String WRONG_SIGN_IN = "That email and password don’t match. Try again.";

	record SignUpRequest(
			@NotBlank(message = "Enter your email address.") @Email(message = "Enter an email address like name@example.com.") @Size(max = 254, message = "That email address is too long.") String email,
			@NotBlank(message = "Choose a password.") String password,
			@Size(max = 80, message = "Use up to 80 characters.") String displayName) {
	}

	record SignInRequest(
			@NotBlank(message = "Enter your email address.") String email,
			@NotBlank(message = "Enter your password.") String password) {
	}

	record ChangePasswordRequest(
			@NotBlank(message = "Enter your current password.") String currentPassword,
			@NotBlank(message = "Choose a new password.") String newPassword) {
	}

	record Me(String email, String displayName) {
		static Me of(AppUser user) {
			return new Me(user.getEmail(), user.getDisplayName());
		}
	}

	private final AccountService accounts;
	private final AuthenticationManager authenticationManager;
	private final SecurityContextRepository contexts;
	private final CsrfAuthenticationStrategy csrfRotation;
	private final FindByIndexNameSessionRepository<? extends Session> sessions;
	private final AttemptLimiter byEmail;
	private final AttemptLimiter byAddress;
	private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

	AuthController(AccountService accounts, AuthenticationManager authenticationManager,
			SecurityContextRepository contexts, CsrfTokenRepository csrfTokens,
			FindByIndexNameSessionRepository<? extends Session> sessions,
			AttemptLimiter signInByEmail, AttemptLimiter attemptsByAddress) {
		this.accounts = accounts;
		this.authenticationManager = authenticationManager;
		this.contexts = contexts;
		this.csrfRotation = new CsrfAuthenticationStrategy(csrfTokens);
		this.sessions = sessions;
		this.byEmail = signInByEmail;
		this.byAddress = attemptsByAddress;
	}

	/** Anyone may create an account for now. It signs them straight in. */
	@PostMapping("/api/auth/signup")
	@ResponseStatus(HttpStatus.CREATED)
	Me signUp(@Valid @RequestBody SignUpRequest body, HttpServletRequest request, HttpServletResponse response) {
		String address = "address:" + request.getRemoteAddr();
		byAddress.check(address);
		byAddress.recordFailure(address); // every sign-up counts, so one address can't create many accounts
		AppUser user = accounts.signUp(body.email(), body.password(), body.displayName());
		signIn(body.email(), body.password(), request, response);
		return Me.of(user);
	}

	@PostMapping("/api/auth/login")
	Me signIn(@Valid @RequestBody SignInRequest body, HttpServletRequest request, HttpServletResponse response) {
		String email = "email:" + Emails.normalise(body.email()).toLowerCase(java.util.Locale.ROOT);
		String address = "address:" + request.getRemoteAddr();
		byEmail.check(email);
		byAddress.check(address);
		try {
			SignedInUser user = signIn(body.email(), body.password(), request, response);
			byEmail.reset(email);
			return Me.of(accounts.get(user.userId()));
		}
		catch (AuthenticationException e) {
			byEmail.recordFailure(email);
			byAddress.recordFailure(address);
			throw new ProblemException(HttpStatus.UNAUTHORIZED, WRONG_SIGN_IN);
		}
	}

	@GetMapping("/api/me")
	Me me(@AuthenticationPrincipal SignedInUser user) {
		return Me.of(accounts.get(user.userId()));
	}

	/** Changing the password signs out every other device. This one stays signed in. */
	@PutMapping("/api/me/password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void changePassword(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody ChangePasswordRequest body,
			HttpServletRequest request) {
		String key = "address:" + request.getRemoteAddr();
		byAddress.check(key);
		if (!accounts.changePassword(user.userId(), body.currentPassword(), body.newPassword())) {
			byAddress.recordFailure(key);
			throw ProblemException.field("currentPassword", "That isn’t your current password.");
		}
		String current = request.getSession().getId();
		sessions.findByPrincipalName(user.getUsername()).keySet().stream()
			.filter(id -> !id.equals(current))
			.forEach(sessions::deleteById);
		request.changeSessionId();
	}

	private SignedInUser signIn(String email, String password, HttpServletRequest request,
			HttpServletResponse response) {
		Authentication auth = authenticationManager
			.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, password));
		if (!(auth.getPrincipal() instanceof SignedInUser user)) {
			throw new BadCredentialsException("Unexpected principal");
		}
		// A new session id on sign-in stops anyone who knew the old one from riding along.
		HttpSession existing = request.getSession(false);
		if (existing != null) {
			request.changeSessionId();
		}
		SecurityContext context = holder.createEmptyContext();
		context.setAuthentication(auth);
		holder.setContext(context);
		contexts.saveContext(context, request, response);
		csrfRotation.onAuthentication(auth, request, response);
		return user;
	}
}
