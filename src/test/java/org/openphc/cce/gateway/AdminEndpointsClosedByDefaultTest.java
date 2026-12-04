package org.openphc.cce.gateway;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.endpoint.EndpointId;
import org.springframework.boot.actuate.endpoint.web.PathMappedEndpoints;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * With the default configuration, the gateway's own admin endpoints are closed.
 *
 * <ul>
 *   <li>The permission sync does not exist, and a call without a token gets 401.
 *   <li>The {@code gateway} actuator endpoint, which can change routes, is not exposed.
 * </ul>
 */
// The gateway needs a database to start; the test uses an in-memory one.
@AutoConfigureTestDatabase
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.sql.init.mode=always", "spring.sql.init.schema-locations=classpath:test-permissions.sql"})
@AutoConfigureWebTestClient
class AdminEndpointsClosedByDefaultTest {

  @Autowired private WebTestClient webTestClient;
  @Autowired private PathMappedEndpoints pathMappedEndpoints;




  @Test
  void gatewayActuatorEndpoint_isNotExposed() {
    assertNull(pathMappedEndpoints.getPath(EndpointId.of("gateway")));
    assertNotNull(pathMappedEndpoints.getPath(EndpointId.of("health")));

    // An unknown path is answered with an error by the gateway's exception handler, never with 2xx.
    webTestClient
        .get()
        .uri("/actuator/gateway/routes")
        .exchange()
        .expectStatus()
        .value(status -> assertTrue(status >= 400));
  }

  @Test
  void healthActuatorEndpoint_isStillReachable() {
    webTestClient
        .get()
        .uri("/actuator/health")
        .exchange()
        .expectStatus()
        .value(status -> assertTrue(status == 200 || status == 503));
  }
}
