package org.openphc.cce.gateway.constants;

/** Constants used across the Gateway Service */
public final class GatewayConstants {

  private GatewayConstants() {
    // Prevent instantiation
  }

  /** Keycloak-related constants */
  public static final class Keycloak {
    private Keycloak() {}

    public static final String GRANT_TYPE_PASSWORD = "password";

    // OAuth2 token-request form parameters
    public static final String PARAM_GRANT_TYPE = "grant_type";
    public static final String PARAM_CLIENT_ID = "client_id";
    public static final String PARAM_CLIENT_SECRET = "client_secret";
    public static final String PARAM_USERNAME = "username";
    public static final String PARAM_PASSWORD = "password";

    // Token-response fields
    public static final String FIELD_ACCESS_TOKEN = "access_token";
    public static final String FIELD_EXPIRES_IN = "expires_in";

  }

  /** HTTP Headers */
  public static final class Headers {
    private Headers() {}

    public static final String AUTHORIZATION = "Authorization";
    public static final String CONTENT_TYPE = "Content-Type";
    public static final String BEARER_PREFIX = "Bearer ";
    public static final String BASIC_PREFIX = "Basic ";

    // Custom headers for downstream services
    public static final String X_USER_NAME = "X-User-Name";
    public static final String X_AUTH_TOKEN = "X-Auth-Token";
  }

  /** HTTP Status messages */
  public static final class Messages {
    private Messages() {}

    public static final String UNAUTHORIZED = "Unauthorized";
    public static final String FORBIDDEN = "Forbidden";
    public static final String INVALID_AUTH_HEADER = "Invalid Authorization header";
    public static final String MISSING_AUTH_HEADER = "Missing or invalid Authorization header";
    public static final String INVALID_TOKEN = "Invalid or expired token";
    public static final String ACCESS_DENIED = "Access denied: Insufficient permissions";
    public static final String TOKEN_VALIDATION_FAILED = "Token validation failed: ";
    public static final String UNKNOWN_USER = "unknown";
    public static final String BASIC_AUTH_DISABLED = "Basic authentication is not enabled";
    public static final String INVALID_BASIC_HEADER = "Malformed Basic Authorization header";
    public static final String TOKEN_EXCHANGE_FAILED =
        "Failed to exchange Basic credentials for a token: ";
  }

  /** JWT Claim names */
  public static final class JwtClaims {
    private JwtClaims() {}

    public static final String PREFERRED_USERNAME = "preferred_username";
    public static final String EMAIL = "email";
  }

  /** Public endpoints that don't require authentication */
  public static final class PublicPaths {
    private PublicPaths() {}

    public static final String ACTUATOR = "/actuator";
    public static final String HEALTH = "/health";
    public static final String INFO = "/info";
    public static final String ROOT = "/";
    public static final String PUBLIC = "/public";
  }

}
