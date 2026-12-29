package uk.recipes.web;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Every API error is application/problem+json. Validation errors add an {@code errors} object of
 * field name to message, e.g. {@code {"errors": {"email": "Enter your email address."}}}.
 */
@RestControllerAdvice
class ProblemHandler extends ResponseEntityExceptionHandler {

	@ExceptionHandler(ProblemException.class)
	ResponseEntity<ProblemDetail> handle(ProblemException e) {
		ProblemDetail body = ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
		if (!e.errors().isEmpty()) {
			body.setProperty("errors", e.errors());
		}
		var response = ResponseEntity.status(e.status());
		if (e instanceof TooManyAttemptsException tooMany) {
			response.header(HttpHeaders.RETRY_AFTER, Long.toString(tooMany.retryAfter().toSeconds()));
		}
		return response.body(body);
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		Map<String, String> errors = new LinkedHashMap<>();
		for (FieldError error : e.getBindingResult().getFieldErrors()) {
			errors.putIfAbsent(error.getField(), error.getDefaultMessage());
		}
		ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "Check the highlighted fields.");
		body.setProperty("errors", errors);
		return handleExceptionInternal(e, body, headers, status, request);
	}
}
