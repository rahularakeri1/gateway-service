package org.openphc.cce.gateway.exception;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Unit tests for {@link GlobalExceptionHandler}.
 *
 * <p>Verifies the standardized error envelope: business and runtime exceptions map to a generic 500
 * with an error id (no internal message), errors with their own status keep it, and bean-validation
 * failures map to 400 with per-field detail. These guard the
 * spec's "no information leakage / standardized error response" requirement at the unit level.
 */
class GlobalExceptionHandlerTest {

  private GlobalExceptionHandler handler;

  @BeforeEach
  void setUp() {
    handler = new GlobalExceptionHandler();
  }

  @Test
  void testHandleGatewayBusinessException_ShouldReturnGeneric500() {
    ResponseEntity<Map<String, Object>> response =
        handler.handleGatewayBusinessException(new GatewayBusinessException("invalid auth header"));

    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    assertEquals("Internal server error", response.getBody().get("message"));
    assertEquals(500, response.getBody().get("status"));
    assertNotNull(response.getBody().get("errorId"));
  }

  @Test
  void testHandleRuntimeException_ShouldNotShowTheInternalMessage() {
    // e.g. a failed host lookup for the service behind a route
    ResponseEntity<Map<String, Object>> response =
        handler.handleRuntimeException(new RuntimeException("Query failed with SERVFAIL: emitter-is-down"));

    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
    assertEquals("Internal server error", response.getBody().get("message"));
    assertFalse(response.getBody().toString().contains("SERVFAIL"));
    assertNotNull(response.getBody().get("errorId"));
  }

  @Test
  void testHandleRuntimeException_GivesEachErrorItsOwnId() {
    Object first = handler.handleRuntimeException(new RuntimeException("a")).getBody().get("errorId");
    Object second = handler.handleRuntimeException(new RuntimeException("b")).getBody().get("errorId");

    assertNotEquals(first, second);
  }

  @Test
  void testHandleResponseStatusException_KeepsTheStatusWithTheStandardText() {
    ResponseEntity<Map<String, Object>> response =
        handler.handleResponseStatusException(
            new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Response took longer than timeout: PT30S to collector:8080"));

    assertEquals(HttpStatus.GATEWAY_TIMEOUT, response.getStatusCode());
    assertEquals("Gateway Timeout", response.getBody().get("message"));
    assertEquals(504, response.getBody().get("status"));
    assertNotNull(response.getBody().get("errorId"));
  }

  @Test
  void testHandleResponseStatusException_ClientErrorHasNoErrorId() {
    ResponseEntity<Map<String, Object>> response =
        handler.handleResponseStatusException(new ResponseStatusException(HttpStatus.NOT_FOUND, "no route for /x"));

    assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    assertEquals("Not Found", response.getBody().get("message"));
    assertNull(response.getBody().get("errorId"));
  }

  @Test
  @SuppressWarnings("unchecked")
  void testHandleValidationExceptions_ShouldReturn400WithFieldErrors() {
    // Arrange
    MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
    BindingResult bindingResult = mock(BindingResult.class);
    FieldError fieldError = new FieldError("request", "permissionName", "must not be blank");
    when(ex.getBindingResult()).thenReturn(bindingResult);
    when(bindingResult.getAllErrors()).thenReturn(List.of(fieldError));

    // Act
    ResponseEntity<Map<String, Object>> response = handler.handleValidationExceptions(ex);

    // Assert
    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertNotNull(response.getBody());
    assertEquals("Validation failed", response.getBody().get("message"));
    assertEquals(HttpStatus.BAD_REQUEST.value(), response.getBody().get("status"));

    Map<String, String> errors = (Map<String, String>) response.getBody().get("errors");
    assertEquals("must not be blank", errors.get("permissionName"));
  }
}
