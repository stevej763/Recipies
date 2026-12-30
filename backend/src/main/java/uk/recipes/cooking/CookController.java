package uk.recipes.cooking;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import uk.recipes.auth.HomeHousehold;
import uk.recipes.cooking.CookApi.CookRequest;
import uk.recipes.cooking.CookApi.CookUpdate;
import uk.recipes.cooking.CookApi.CookView;

@RestController
class CookController {

	private final HomeHousehold home;
	private final CookService cooks;

	CookController(HomeHousehold home, CookService cooks) {
		this.home = home;
		this.cooks = cooks;
	}

	@Operation(summary = "I made this", description = "Logs a cook. With no body it is today, in the UK.")
	@PostMapping("/api/recipes/{id}/cooks")
	@ResponseStatus(HttpStatus.CREATED)
	CookView create(@PathVariable UUID id,
			@Valid @RequestBody(required = false) CookRequest body) {
		return cooks.create(home.id(), id, body);
	}

	@PatchMapping("/api/cooks/{id}")
	CookView update(@PathVariable UUID id,
			@Valid @RequestBody CookUpdate body) {
		return cooks.update(home.id(), id, body);
	}

	@DeleteMapping("/api/cooks/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID id) {
		cooks.delete(home.id(), id);
	}
}
