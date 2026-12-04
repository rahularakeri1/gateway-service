package org.openphc.cce.gateway.exception;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  static final String INTERNAL_SERVER_ERROR = "Internal server error";

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<Map<String, Object>> handleValidationExceptions(
      MethodArgumentNotValidException ex) {
    logger.error("Validation exception occurred", ex);

    Map<String, Object> response = new HashMap<>();
    Map<String, String> errors = new HashMap<>();

    ex.getBindingResult()
        .getAllErrors()
        .forEach(
            (error) -> {
              String fieldName = ((FieldError) error).getField();
              String errorMessage = error.getDefaultMessage();
              errors.put(fieldName, errorMessage);
            });

    response.put("message", "Validation failed");
    response.put("errors", errors);
    response.put("status", HttpStatus.BAD_REQUEST.value());

    return ResponseEntity.badRequest().body(response);
  }

  /**
   * An error that carries its own HTTP status (for example 504 when the service behind a route does
   * not answer in time) keeps that status. The answer has only the standard status text.
   */
  @ExceptionHandler(ResponseStatusException.class)
  public ResponseEntity<Map<String, Object>> handleResponseStatusException(ResponseStatusException ex) {
    HttpStatusCode status = ex.getStatusCode();
    HttpStatus known = HttpStatus.resolve(status.value());
    String message = known != null ? known.getReasonPhrase() : "Error";
    if (status.is5xxServerError()) {
      String errorId = UUID.randomUUID().toString();
      logger.error("Request failed with {} [errorId={}]", status.value(), errorId, ex);
      return ResponseEntity.status(status).body(body(message, status.value(), errorId));
    }
    logger.warn("Request failed with {}: {}", status.value(), ex.getMessage());
    return ResponseEntity.status(status).body(body(message, status.value(), null));
  }

  @ExceptionHandler(GatewayBusinessException.class)
  public ResponseEntity<Map<String, Object>> handleGatewayBusinessException(
      GatewayBusinessException ex) {
    return internalServerError(ex);
  }

  @ExceptionHandler(RuntimeException.class)
  public ResponseEntity<Map<String, Object>> handleRuntimeException(RuntimeException ex) {
    return internalServerError(ex);
  }

  /**
   * A 500 answer says only "Internal server error" and an error id: the exception's message can
   * name hosts, addresses or other internal details. The full error is logged with the same id.
   */
  private ResponseEntity<Map<String, Object>> internalServerError(RuntimeException ex) {
    String errorId = UUID.randomUUID().toString();
    logger.error("Request failed [errorId={}]", errorId, ex);
    return ResponseEntity.internalServerError()
        .body(body(INTERNAL_SERVER_ERROR, HttpStatus.INTERNAL_SERVER_ERROR.value(), errorId));
  }

  private static Map<String, Object> body(String message, int status, String errorId) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("message", message);
    body.put("status", status);
    if (errorId != null) {
      body.put("errorId", errorId);
    }
    return body;
  }
}
