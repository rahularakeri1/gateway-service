package org.openphc.cce.gateway.security;

import static org.junit.jupiter.api.Assertions.*;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * {@link JwtUtil#validateToken} against a local server that answers like Keycloak's JWKS endpoint
 * ({@code <issuer>/protocol/openid-connect/certs}), with tokens signed by real RSA and EC keys.
 */
class JwtUtilValidationTest {

  private static final String AUDIENCE = "account";

  private static HttpServer keycloak;
  private static String issuer;
  private static RSAKey rsaKey;
  private static ECKey ecKey;
  private static final AtomicInteger jwksCalls = new AtomicInteger();

  private JwtUtil jwtUtil;

  @BeforeAll
  static void startKeycloak() throws Exception {
    rsaKey = new RSAKeyGenerator(2048).keyID("rsa-1").algorithm(JWSAlgorithm.RS256).generate();
    ecKey = new ECKeyGenerator(Curve.P_256).keyID("ec-1").algorithm(JWSAlgorithm.ES256).generate();
    byte[] jwks =
        new JWKSet(java.util.List.of(rsaKey.toPublicJWK(), ecKey.toPublicJWK()))
            .toString()
            .getBytes(StandardCharsets.UTF_8);

    keycloak = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    keycloak.createContext(
        "/realms/cce/protocol/openid-connect/certs",
        exchange -> {
          jwksCalls.incrementAndGet();
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, jwks.length);
          exchange.getResponseBody().write(jwks);
          exchange.close();
        });
    keycloak.start();
    issuer = "http://127.0.0.1:" + keycloak.getAddress().getPort() + "/realms/cce";
  }

  @AfterAll
  static void stopKeycloak() {
    keycloak.stop(0);
  }

  @BeforeEach
  void setUp() {
    jwtUtil = new JwtUtil();
    ReflectionTestUtils.setField(jwtUtil, "issuer", issuer);
    ReflectionTestUtils.setField(jwtUtil, "audience", AUDIENCE);
  }

  @Test
  void acceptsATokenSignedByTheRealmsRsaKey() throws Exception {
    assertTrue(jwtUtil.validateToken(sign(rsa(), JWSAlgorithm.RS256, "rsa-1", claims().build())));
  }

  @Test
  void acceptsATokenSignedByTheRealmsEcKey() throws Exception {
    assertTrue(jwtUtil.validateToken(sign(new ECDSASigner(ecKey), JWSAlgorithm.ES256, "ec-1", claims().build())));
  }

  @Test
  void acceptsATokenWhoseAudienceListContainsTheGateway() throws Exception {
    JWTClaimsSet withTwoAudiences =
        claims().audience(java.util.List.of("realm-management", AUDIENCE)).build();

    assertTrue(jwtUtil.validateToken(sign(rsa(), JWSAlgorithm.RS256, "rsa-1", withTwoAudiences)));
  }

  @Test
  void refusesAnotherAudience() throws Exception {
    assertFalse(jwtUtil.validateToken(
        sign(rsa(), JWSAlgorithm.RS256, "rsa-1", claims().audience("other-client").build())));
  }

  @Test
  void refusesAnotherIssuer() throws Exception {
    assertFalse(jwtUtil.validateToken(
        sign(rsa(), JWSAlgorithm.RS256, "rsa-1", claims().issuer(issuer + "-other").build())));
  }

  @Test
  void refusesAnExpiredToken() throws Exception {
    JWTClaimsSet expired = claims().expirationTime(Date.from(Instant.now().minusSeconds(5))).build();

    assertFalse(jwtUtil.validateToken(sign(rsa(), JWSAlgorithm.RS256, "rsa-1", expired)));
  }

  @Test
  void refusesATokenSignedByAKeyTheRealmDoesNotHave() throws Exception {
    RSAKey stranger = new RSAKeyGenerator(2048).keyID("rsa-1").generate();

    assertFalse(jwtUtil.validateToken(
        sign(new RSASSASigner(stranger), JWSAlgorithm.RS256, "rsa-1", claims().build())));
  }

  @Test
  void refusesAnHmacSignedToken() throws Exception {
    byte[] secret = "a-shared-secret-that-is-at-least-256-bits-long".getBytes(StandardCharsets.UTF_8);

    assertFalse(jwtUtil.validateToken(
        sign(new MACSigner(secret), JWSAlgorithm.HS256, "rsa-1", claims().build())));
  }

  @Test
  void refusesSomethingThatIsNotAToken() {
    assertFalse(jwtUtil.validateToken("not-a-jwt"));
  }

  @Test
  void keepsTheRealmsKeysInsteadOfFetchingThemForEveryToken() throws Exception {
    int before = jwksCalls.get();
    for (int i = 0; i < 5; i++) {
      assertTrue(jwtUtil.validateToken(sign(rsa(), JWSAlgorithm.RS256, "rsa-1", claims().build())));
    }

    assertTrue(jwksCalls.get() - before <= 1, "JWKS fetched " + (jwksCalls.get() - before) + " times");
  }

  private static JWTClaimsSet.Builder claims() {
    Instant now = Instant.now();
    return new JWTClaimsSet.Builder()
        .issuer(issuer)
        .audience(AUDIENCE)
        .subject("user-1")
        .issueTime(Date.from(now))
        .expirationTime(Date.from(now.plusSeconds(300)));
  }

  private static JWSSigner rsa() throws Exception {
    return new RSASSASigner(rsaKey);
  }

  private static String sign(JWSSigner signer, JWSAlgorithm algorithm, String keyId, JWTClaimsSet claims)
      throws Exception {
    SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(algorithm).keyID(keyId).build(), claims);
    jwt.sign(signer);
    return jwt.serialize();
  }
}
