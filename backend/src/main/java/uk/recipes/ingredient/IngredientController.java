package uk.recipes.ingredient;

import java.util.List;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@RestController
class IngredientController {

	record ParseRequest(
			@NotNull @Size(max = 300, message = "Use up to 300 lines.") List<@Size(max = 500, message = "Keep each line under 500 characters.") String> lines) {
	}

	record ParseResponse(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<LineView> lines) {
	}

	private final IngredientLineParser parser;

	IngredientController(IngredientLineParser parser) {
		this.parser = parser;
	}

	/** Reads lines without saving anything, e.g. to show what a pasted list will become. Blank lines are dropped. */
	@PostMapping("/api/ingredients/parse")
	ParseResponse parse(@Valid @RequestBody ParseRequest body) {
		return new ParseResponse(parser.parseAll(body.lines()).stream().map(LineView::of).toList());
	}
}
