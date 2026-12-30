package uk.recipes.importing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import jakarta.validation.Valid;
import uk.recipes.auth.SignedInUser;
import uk.recipes.importing.ImportApi.ImportView;
import uk.recipes.importing.ImportApi.LinkRequest;
import uk.recipes.importing.ImportApi.ReadRequest;
import uk.recipes.importing.ImportApi.TextRequest;
import uk.recipes.recipe.RecipeApi.RecipeRequest;
import uk.recipes.recipe.RecipeApi.RecipeView;
import uk.recipes.web.ProblemException;

@RestController
class ImportController {

	private final ImportService imports;

	ImportController(ImportService imports) {
		this.imports = imports;
	}

	/**
	 * Reads the recipe data on a web page into a draft. A page that can't be used gets 422 with
	 * {@code "pasteInstead": true}, and the app offers to sort pasted text instead.
	 */
	@PostMapping("/api/imports/link")
	@ResponseStatus(HttpStatus.CREATED)
	ImportView link(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody LinkRequest body) {
		return imports.fromLink(user.householdId(), body.url());
	}

	/** Sorts pasted text into name, ingredients and method, as a draft. */
	@PostMapping("/api/imports/text")
	@ResponseStatus(HttpStatus.CREATED)
	ImportView text(@AuthenticationPrincipal SignedInUser user, @Valid @RequestBody TextRequest body) {
		return imports.fromText(user.householdId(), body.text());
	}

	@Operation(description = "A photo of a recipe page: a JPEG, PNG or WebP of up to 10 MB, as the multipart field "
			+ "\"file\". It is kept as a re-encoded JPEG with no location data. Read it with /read, which sends it to "
			+ "the AI service. 409 with aiOff or aiLimit when AI can't read photos now.")
	@PostMapping(path = "/api/imports/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	ImportView photo(@AuthenticationPrincipal SignedInUser user,
			@RequestPart(name = "file", required = false) MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw ProblemException.field("file", "Choose a photo.");
		}
		try {
			return imports.fromPhoto(user.householdId(), file.getBytes());
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Reads a photo draft with AI: the whole photo, or the ingredients box and an optional method box. */
	@PostMapping("/api/imports/{id}/read")
	ImportView read(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@Valid @RequestBody(required = false) ReadRequest body) {
		return imports.read(user.householdId(), id, body);
	}

	@Operation(responses = @ApiResponse(responseCode = "200",
			content = @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary"))))
	@GetMapping("/api/imports/{id}/photo")
	ResponseEntity<byte[]> photo(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		byte[] bytes = imports.photo(user.householdId(), id).orElseThrow(ProblemException::notFound);
		return ResponseEntity.ok()
			.contentType(MediaType.IMAGE_JPEG)
			.cacheControl(CacheControl.noStore())
			.body(bytes);
	}

	@GetMapping("/api/imports/{id}")
	ImportView get(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		return imports.get(user.householdId(), id);
	}

	@DeleteMapping("/api/imports/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void discard(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		imports.discard(user.householdId(), id);
	}

	/** Saves the checked recipe and deletes the draft. */
	@PostMapping("/api/imports/{id}/save")
	@ResponseStatus(HttpStatus.CREATED)
	RecipeView save(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@Valid @RequestBody RecipeRequest body) {
		return imports.save(user.householdId(), id, body);
	}
}
