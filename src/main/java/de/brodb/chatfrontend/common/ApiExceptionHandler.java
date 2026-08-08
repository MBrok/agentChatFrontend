package de.brodb.chatfrontend.common;

import java.time.Instant;
import java.util.Map;
import java.util.NoSuchElementException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Keeps API errors as JSON with a stable shape, never the HTML shell. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, Object>> notFound(NoSuchElementException e) {
        return body(HttpStatus.NOT_FOUND, "not_found", e.getMessage());
    }

    @ExceptionHandler(MissingCredentialException.class)
    public ResponseEntity<Map<String, Object>> missingCredential(MissingCredentialException e) {
        return body(HttpStatus.UNAUTHORIZED, "missing_credential", e.getMessage());
    }

    /**
     * A missing or mismatched APP_SECRET_KEY is a deployment problem, not a bug.
     * 503 with the reason, so the UI can say what to do instead of showing a
     * bare 500.
     */
    @ExceptionHandler(SecretKeyUnavailableException.class)
    public ResponseEntity<Map<String, Object>> secretKey(SecretKeyUnavailableException e) {
        return body(HttpStatus.SERVICE_UNAVAILABLE, "secret_key_unavailable", e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
        var first = e.getBindingResult().getFieldErrors().stream().findFirst();
        String message = first
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .orElse("Request validation failed");
        return body(HttpStatus.BAD_REQUEST, "invalid_request", message);
    }

    private static ResponseEntity<Map<String, Object>> body(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of(
                "code", code,
                "message", message == null ? status.getReasonPhrase() : message,
                "timestamp", Instant.now().toString()));
    }
}
