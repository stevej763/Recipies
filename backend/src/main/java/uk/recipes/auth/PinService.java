package uk.recipes.auth;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import uk.recipes.web.ProblemException;

/** The household's PIN, kept as a bcrypt hash. Until someone chooses one, there is none. */
@Service
class PinService {

	static final String RULE = "Use 4 to 8 numbers.";
	static final String ALREADY_CHOSEN = "A PIN has already been chosen. Enter it to make changes.";

	private final JdbcClient jdbc;
	private final HomeHousehold home;
	private final PasswordEncoder encoder;

	PinService(JdbcClient jdbc, HomeHousehold home, PasswordEncoder encoder) {
		this.jdbc = jdbc;
		this.home = home;
		this.encoder = encoder;
	}

	boolean isChosen() {
		return hash().isPresent();
	}

	/** Only while no PIN has been chosen; the check and the write are one statement, so two at once can't both win. */
	void choose(String field, String pin) {
		check(field, pin);
		int updated = jdbc.sql("update household set pin_hash = :hash where id = :id and pin_hash is null")
			.param("hash", encoder.encode(pin)).param("id", home.id()).update();
		if (updated == 0) {
			throw new ProblemException(HttpStatus.CONFLICT, ALREADY_CHOSEN);
		}
	}

	boolean matches(String pin) {
		return pin != null && hash().map(hash -> encoder.matches(pin, hash)).orElse(false);
	}

	void change(String field, String newPin) {
		check(field, newPin);
		jdbc.sql("update household set pin_hash = :hash where id = :id")
			.param("hash", encoder.encode(newPin)).param("id", home.id()).update();
	}

	private Optional<String> hash() {
		return jdbc.sql("select pin_hash from household where id = :id").param("id", home.id())
			.query((rs, row) -> Optional.ofNullable(rs.getString(1))).single();
	}

	private static void check(String field, String pin) {
		if (pin == null || !pin.matches("[0-9]{4,8}")) {
			throw ProblemException.field(field, RULE);
		}
	}
}
