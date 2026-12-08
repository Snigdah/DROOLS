package com.example.droolspoc.exception;

import leads.ruleengine.core.exception.FlowNotConfiguredException;
import leads.ruleengine.core.lookup.LookupFailedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(
            MethodArgumentNotValidException ex) {

        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fe -> fieldErrors.put(fe.getField(), fe.getDefaultMessage()));

        Map<String, Object> body = base(HttpStatus.BAD_REQUEST, "Validation failed");
        body.put("fieldErrors", fieldErrors);
        return ResponseEntity.badRequest().body(body);
    }

    /** Missing flow mapping or agenda groups. The library leaves this to the host. */
    @ExceptionHandler(FlowNotConfiguredException.class)
    public ResponseEntity<Map<String, Object>> handleFlowNotConfigured(
            FlowNotConfiguredException ex) {

        Map<String, Object> body = base(HttpStatus.BAD_REQUEST, "Flow not configured");
        body.put("message", ex.getMessage());
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * A lookup method rejected the request (unknown user, account, ...). The rule engine stops at the first
     * failing lookup and rethrows its exception unchanged, so the lookup's own status (422) is kept.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleLookupRejected(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        Map<String, Object> body = base(status, status.getReasonPhrase());
        body.put("message", ex.getReason());
        return ResponseEntity.status(status).body(body);
    }

    /** A lookup failed with a checked exception (wrapped by the library). */
    @ExceptionHandler(LookupFailedException.class)
    public ResponseEntity<Map<String, Object>> handleLookupFailed(LookupFailedException ex) {
        Map<String, Object> body = base(HttpStatus.INTERNAL_SERVER_ERROR, "Lookup failed");
        body.put("message", ex.getMessage());
        return ResponseEntity.internalServerError().body(body);
    }

    /** Decision engine (4.3.0): no META_DECISION_FLOW row for the request class. */
    @ExceptionHandler(leads.ruleengine.decision.exception.FlowNotConfiguredException.class)
    public ResponseEntity<Map<String, Object>> handleDecisionFlowNotConfigured(
            leads.ruleengine.decision.exception.FlowNotConfiguredException ex) {

        Map<String, Object> body = base(HttpStatus.BAD_REQUEST, "Decision flow not configured");
        body.put("message", ex.getMessage());
        return ResponseEntity.badRequest().body(body);
    }

    /** Decision engine (4.3.0): a lookup failed with a checked exception (wrapped by the library). */
    @ExceptionHandler(leads.ruleengine.decision.lookup.LookupFailedException.class)
    public ResponseEntity<Map<String, Object>> handleDecisionLookupFailed(
            leads.ruleengine.decision.lookup.LookupFailedException ex) {

        Map<String, Object> body = base(HttpStatus.INTERNAL_SERVER_ERROR, "Lookup failed");
        body.put("message", ex.getMessage());
        return ResponseEntity.internalServerError().body(body);
    }

    private Map<String, Object> base(HttpStatus status, String error) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", error);
        return body;
    }
}
