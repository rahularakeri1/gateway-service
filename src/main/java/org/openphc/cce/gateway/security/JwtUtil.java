package org.openphc.cce.gateway.security;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.JWTParser;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.openphc.cce.gateway.constants.GatewayConstants;
import org.openphc.cce.gateway.exception.GatewayBusinessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Checks Keycloak access tokens and reads their claims.
 *
 * <p>It uses Spring Security's JWT support ({@code spring-security-oauth2-jose}, built on Nimbus
 * JOSE + JWT) without Spring Security's web configuration: the gateway's own filters decide what a
 * request may do.
 */
@Component
public class JwtUtil {

  @Value("${jwt.issuer:issuer}")
  private String issuer;

  @Value("${jwt.audience:cce-gateway}")
  private String audience;

  @Value("${jwt.roles-claim-path:resource_access.cce-gateway.roles}")
  private String rolesClaimPath;

  private static final Logger logger = LoggerFactory.getLogger(JwtUtil.class);

  /** The algorithms Keycloak may sign a token with. */
  private static final Set<SignatureAlgorithm> ALGORITHMS =
      Set.of(
          SignatureAlgorithm.RS256,
          SignatureAlgorithm.RS384,
          SignatureAlgorithm.RS512,
          SignatureAlgorithm.ES256,
          SignatureAlgorithm.ES384,
          SignatureAlgorithm.ES512);

  /** Built on first use. It keeps Keycloak's signing keys and fetches them again for a new key id. */
  private volatile JwtDecoder decoder;

  /**
   * True when the token is signed by one of the realm's keys (read from the realm's JWKS endpoint)
   * with one of {@link #ALGORITHMS}, comes from the configured issuer, is meant for the configured
   * audience, and is within its validity time (no leeway).
   */
  public Boolean validateToken(String token) {
    try {
      decoder().decode(token);
      return true;
    } catch (Exception e) {
      logger.error("Error validating token", e);
      return false;
    }
  }

  private JwtDecoder decoder() {
    JwtDecoder current = decoder;
    if (current == null) {
      synchronized (this) {
        current = decoder;
        if (current == null) {
          NimbusJwtDecoder nimbus =
              NimbusJwtDecoder.withJwkSetUri(issuer + "/protocol/openid-connect/certs")
                  .jwsAlgorithms(algorithms -> algorithms.addAll(ALGORITHMS))
                  .build();
          nimbus.setJwtValidator(
              new DelegatingOAuth2TokenValidator<>(
                  new JwtTimestampValidator(Duration.ZERO),
                  new JwtIssuerValidator(issuer),
                  new JwtClaimValidator<Collection<String>>(
                      JwtClaimNames.AUD, aud -> aud != null && aud.contains(audience))));
          decoder = nimbus;
          current = nimbus;
        }
      }
    }
    return current;
  }

  public String extractTokenFromHeader(String authHeader) {
    if (authHeader != null && authHeader.startsWith(GatewayConstants.Headers.BEARER_PREFIX)) {
      return authHeader.substring(GatewayConstants.Headers.BEARER_PREFIX.length());
    }

    throw new GatewayBusinessException(GatewayConstants.Messages.INVALID_AUTH_HEADER);
  }

  /**
   * Extract permissions from a configurable JWT claim path.
   *
   * <p>The path is configured via {@code jwt.roles-claim-path} and supports dot-separated
   * traversal into nested claims. The last segment must resolve to a list of strings.
   *
   * <p>Examples:
   * <ul>
   *   <li>{@code realm_access.roles} — reads {@code realm_access.roles}
   *   <li>{@code resource_access.cce-gateway.roles} — reads client-level roles
   * </ul>
   *
   * @param token JWT token
   * @return List of permission strings (e.g., ["USER_READ", "USER_WRITE"])
   */
  public List<String> extractPermissions(String token) {
    try {
      JWTClaimsSet claims = claims(token);
      // The rolesClaimPath is split into a top-level JWT claim and a remaining nested path.
      // The first split(limit=2) ensures only the first dot is used, so keys containing dots
      // or hyphens (like "cce-gateway") in deeper segments are handled correctly.
      //
      // Example: rolesClaimPath = "resource_access.cce-gateway.roles"
      //   pathSegments[0] = "resource_access"        → top-level JWT claim
      //   pathSegments[1] = "cce-gateway.roles"   → nested path within that claim
      //
      // The JWT claim "resource_access" resolves to:
      //   { "cce-gateway": { "roles": ["HTTPBIN_READ", "HTTPBIN_WRITE"] }, ... }
      //
      // The loop then walks the remaining segments to reach the "roles" list:
      //   Step 1: traverse into "cce-gateway" map
      //   Step 2: read "roles" list from that map
      //
      // For a simpler path like "realm_access.roles", the loop is skipped entirely
      // since there are no intermediate segments — "roles" is read directly.
      String[] pathSegments = rolesClaimPath.split("\\.", 2);

      if (pathSegments.length < 2) {
        logger.warn("Invalid roles-claim-path '{}': expected at least two segments", rolesClaimPath);
        return new ArrayList<>();
      }

      Map<String, Object> currentMap = asMap(claims.getClaim(pathSegments[0]));
      if (currentMap == null) {
        logger.warn("Claim '{}' not found in token", pathSegments[0]);
        return new ArrayList<>();
      }

      String[] remainingSegments = pathSegments[1].split("\\.");
      for (int i = 0; i < remainingSegments.length - 1; i++) {
        Map<String, Object> nestedMap = asMap(currentMap.get(remainingSegments[i]));
        if (nestedMap == null) {
          logger.warn("Segment '{}' in path '{}' did not resolve to a map", remainingSegments[i], rolesClaimPath);
          return new ArrayList<>();
        }
        currentMap = nestedMap;
      }

      String lastSegment = remainingSegments[remainingSegments.length - 1];
      Object rolesObj = currentMap.get(lastSegment);

      if (rolesObj instanceof List<?> list) {
        List<String> roles = new ArrayList<>();
        for (Object role : list) {
          roles.add(String.valueOf(role));
        }
        logger.debug("Extracted permissions from '{}': {}", rolesClaimPath, roles);
        return roles;
      }

      logger.warn("No roles found at path '{}' in token", rolesClaimPath);
      return new ArrayList<>();
    } catch (Exception e) {
      logger.error("Error extracting permissions from token using path '{}'", rolesClaimPath, e);
      return new ArrayList<>();
    }
  }

  /**
   * Extract username from JWT token
   *
   * @param token JWT token
   * @return Username from token (tries preferred_username, then sub, then email)
   */
  public String extractUsername(String token) {
    try {
      JWTClaimsSet claims = claims(token);

      // Try preferred_username (most common in Keycloak)
      String username = stringClaim(claims, GatewayConstants.JwtClaims.PREFERRED_USERNAME);
      if (username != null && !username.isEmpty()) {
        logger.debug("Extracted username from preferred_username: {}", username);
        return username;
      }

      // Fallback to subject (user ID)
      String subject = claims.getSubject();
      if (subject != null && !subject.isEmpty()) {
        logger.debug("Extracted username from subject: {}", subject);
        return subject;
      }

      // Fallback to email
      String email = stringClaim(claims, GatewayConstants.JwtClaims.EMAIL);
      if (email != null && !email.isEmpty()) {
        logger.debug("Extracted username from email: {}", email);
        return email;
      }

      logger.warn("No username claim found in token");
      return GatewayConstants.Messages.UNKNOWN_USER;
    } catch (Exception e) {
      logger.error("Error extracting username from token", e);
      return "unknown";
    }
  }

  /** The claims of a token, read without checking its signature (validateToken does that). */
  private static JWTClaimsSet claims(String token) throws java.text.ParseException {
    return JWTParser.parse(token).getJWTClaimsSet();
  }

  private static String stringClaim(JWTClaimsSet claims, String name) {
    return claims.getClaim(name) instanceof String value ? value : null;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> asMap(Object value) {
    return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
  }
}
