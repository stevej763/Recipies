package uk.recipes.ai;

import java.time.LocalDate;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;

@RestController
class AiController {

	private final AiCalls calls;

	AiController(AiCalls calls) {
		this.calls = calls;
	}

	record AiStatusView(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "An API key is set. Without one, hide AI and photo reading") boolean on,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "This month's spending has reached the limit") boolean limitReached,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "When the monthly limit starts again") LocalDate resetsOn) {
	}

	@Operation(summary = "Whether AI ideas and photo reading can be used now")
	@GetMapping("/api/ai")
	AiStatusView status() {
		AiCalls.Status s = calls.status();
		return new AiStatusView(s.on(), s.limitReached(), s.resetsOn());
	}
}
