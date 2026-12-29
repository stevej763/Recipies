package uk.recipes.photo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Locale;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartFile;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import uk.recipes.auth.SignedInUser;
import uk.recipes.web.ProblemException;

@RestController
class PhotoController {

	private final PhotoService photos;

	PhotoController(PhotoService photos) {
		this.photos = photos;
	}

	@Operation(description = "A JPEG, PNG or WebP of up to 10 MB, as the multipart field \"file\". "
			+ "It is stored as a re-encoded JPEG with no location or other EXIF data.")
	@PostMapping(path = "/api/cooks/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	PhotoView add(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@RequestPart(name = "file", required = false) MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw ProblemException.field("file", "Choose a photo.");
		}
		try {
			return photos.addDishPhoto(user.householdId(), id, file.getBytes());
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * Only for the signed-in household. The browser keeps a private copy but asks each time whether it is
	 * still allowed, so a photo can't be seen after signing out.
	 */
	@Operation(responses = @ApiResponse(responseCode = "200",
			content = @Content(mediaType = "image/jpeg", schema = @Schema(type = "string", format = "binary"))))
	@GetMapping("/api/photos/{id}")
	ResponseEntity<byte[]> get(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id,
			@Parameter(schema = @Schema(allowableValues = { "large", "small" })) @RequestParam(defaultValue = "large") String size,
			WebRequest request) {
		PhotoService.Size wanted = switch (size.toLowerCase(Locale.ROOT)) {
			case "large" -> PhotoService.Size.LARGE;
			case "small" -> PhotoService.Size.SMALL;
			default -> throw ProblemException.field("size", "Choose large or small.");
		};
		// A photo never changes once stored, so its id and size are its tag.
		String etag = "\"" + id + "-" + wanted.name().toLowerCase(Locale.ROOT) + "\"";
		if (!photos.exists(user.householdId(), id)) {
			throw ProblemException.notFound();
		}
		if (request.checkNotModified(etag)) {
			return null; // 304: the browser's copy is still good
		}
		byte[] bytes = photos.read(user.householdId(), id, wanted).orElseThrow(ProblemException::notFound);
		return ResponseEntity.ok()
			.contentType(MediaType.IMAGE_JPEG)
			.eTag(etag)
			.cacheControl(CacheControl.noCache().cachePrivate())
			.body(bytes);
	}

	@DeleteMapping("/api/photos/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal SignedInUser user, @PathVariable UUID id) {
		photos.delete(user.householdId(), id);
	}
}
