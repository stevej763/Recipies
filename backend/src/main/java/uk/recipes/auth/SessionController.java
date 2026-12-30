package uk.recipes.auth;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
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
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import uk.recipes.web.AttemptLimiter;
import uk.recipes.web.ProblemException;

/**
 * Reading is open to anyone. Changes need this browser's session to be unlocked with the household's PIN.
 * Locking is Spring Security's logout, at {@code POST /api/session/lock}.
 */
@RestController
class SessionController {

	static final String WRONG_PIN = "That PIN isn’t right. Try again.";
	static final String WRONG_CURRENT_PIN = "That isn’t the current PIN.";
	static final String CHOOSE_FIRST = "No PIN has been chosen yet. Choose one first.";
	/** Every guess from anywhere counts towards this key, so a short PIN can't be swept from many addresses. */
	static final String EVERYONE = "everyone";

	record SessionView(boolean pinChosen, boolean unlocked) {
	}

	record PinRequest(@NotBlank(message = "Enter the PIN.") String pin) {
	}

	record ChangePinRequest(
			@NotBlank(message = "Enter the current PIN.") String currentPin,
			@NotBlank(message = "Choose a new PIN.") String newPin) {
	}

	private final PinService pins;
	private final HomeHousehold home;
	private final SecurityContextRepository contexts;
	private final CsrfAuthenticationStrategy csrfRotation;
	private final FindByIndexNameSessionRepository<? extends Session> sessions;
	private final AttemptLimiter byAddress;
	private final AttemptLimiter total;
	private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

	SessionController(PinService pins, HomeHousehold home, SecurityContextRepository contexts,
			CsrfTokenRepository csrfTokens, FindByIndexNameSessionRepository<? extends Session> sessions,
			AttemptLimiter pinByAddress, AttemptLimiter pinTotal) {
		this.pins = pins;
		this.home = home;
		this.contexts = contexts;
		this.csrfRotation = new CsrfAuthenticationStrategy(csrfTokens);
		this.sessions = sessions;
		this.byAddress = pinByAddress;
		this.total = pinTotal;
	}

	@GetMapping("/api/session")
	SessionView session() {
		return new SessionView(pins.isChosen(), isUnlocked());
	}

	/** The first visit after setting up (or after the PIN is cleared) chooses it, and is unlocked. */
	@PostMapping("/api/session/pin")
	SessionView choose(@Valid @RequestBody PinRequest body, HttpServletRequest request, HttpServletResponse response) {
		pins.choose("pin", body.pin());
		unlock(request, response);
		return new SessionView(true, true);
	}

	@PostMapping("/api/session/unlock")
	SessionView unlock(@Valid @RequestBody PinRequest body, HttpServletRequest request,
			HttpServletResponse response) {
		String address = address(request);
		byAddress.check(address);
		total.check(EVERYONE);
		if (!pins.isChosen()) {
			throw new ProblemException(HttpStatus.CONFLICT, CHOOSE_FIRST);
		}
		if (!pins.matches(body.pin())) {
			byAddress.recordFailure(address);
			total.recordFailure(EVERYONE);
			throw new ProblemException(HttpStatus.UNAUTHORIZED, WRONG_PIN);
		}
		byAddress.reset(address);
		unlock(request, response);
		return new SessionView(true, true);
	}

	/** Changing the PIN locks every other device. This one stays unlocked. */
	@PutMapping("/api/session/pin")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void change(@Valid @RequestBody ChangePinRequest body, HttpServletRequest request) {
		String address = address(request);
		byAddress.check(address);
		total.check(EVERYONE);
		if (!pins.matches(body.currentPin())) {
			byAddress.recordFailure(address);
			total.recordFailure(EVERYONE);
			throw ProblemException.field("currentPin", WRONG_CURRENT_PIN);
		}
		pins.change("newPin", body.newPin());
		String current = request.getSession().getId();
		sessions.findByPrincipalName(principalName()).keySet().stream()
			.filter(id -> !id.equals(current))
			.forEach(sessions::deleteById);
		request.changeSessionId();
	}

	private boolean isUnlocked() {
		Authentication auth = holder.getContext().getAuthentication();
		return auth instanceof UsernamePasswordAuthenticationToken && auth.isAuthenticated();
	}

	private void unlock(HttpServletRequest request, HttpServletResponse response) {
		// A new session id on unlocking stops anyone who knew the old one from riding along.
		if (request.getSession(false) != null) {
			request.changeSessionId();
		}
		// The principal is the household's id, which is also the session's principal name, so a PIN change can
		// find every unlocked session.
		Authentication auth = UsernamePasswordAuthenticationToken.authenticated(principalName(), null, List.of());
		SecurityContext context = holder.createEmptyContext();
		context.setAuthentication(auth);
		holder.setContext(context);
		contexts.saveContext(context, request, response);
		csrfRotation.onAuthentication(auth, request, response);
	}

	private String principalName() {
		return home.id().toString();
	}

	private static String address(HttpServletRequest request) {
		return "address:" + request.getRemoteAddr();
	}
}
