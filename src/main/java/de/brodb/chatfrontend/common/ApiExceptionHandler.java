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

    @ExceptionHandler(de.brodb.chatfrontend.chat.ChatService.AgentLockedException.class)
    public ResponseEntity<Map<String, Object>> agentLocked(
            de.brodb.chatfrontend.chat.ChatService.AgentLockedException e) {
        return body(HttpStatus.CONFLICT, "agent_locked", e.getMessage());
    }

    /**
     * A duplicate key or a dangling reference is the caller's problem, not a
     * server fault. Reported as 409 with the constraint hinted at, rather than
     * as a bare 500 with a stack trace in the log.
     */
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> conflict(
            org.springframework.dao.DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        boolean duplicate = message != null
                && (message.contains("unique") || message.toLowerCase().contains("eindeutig"));
        return body(HttpStatus.CONFLICT, duplicate ? "duplicate" : "constraint_violation",
                duplicate ? "Ein Eintrag mit diesem Schlüssel existiert bereits."
                        : "Die Änderung verletzt eine Datenbank-Bedingung.");
    }

    @ExceptionHandler(de.brodb.chatfrontend.session.SessionTokenFactory.InvalidCredentialsException.class)
    public ResponseEntity<Map<String, Object>> invalidCredentials(
            de.brodb.chatfrontend.session.SessionTokenFactory.InvalidCredentialsException e) {
        return body(HttpStatus.UNAUTHORIZED, "invalid_credentials", e.getMessage());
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
