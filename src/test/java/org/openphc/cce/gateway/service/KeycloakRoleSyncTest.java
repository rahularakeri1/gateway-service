package org.openphc.cce.gateway.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.openphc.cce.gateway.config.KeycloakRoleSyncConfig;
import org.openphc.cce.gateway.config.KeycloakRoleSyncProperties;
import org.openphc.cce.gateway.security.PermissionConfig.PermissionRule;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the role sync, with the real Keycloak admin client, against a small local server that
 * answers like Keycloak's admin API.
 */
class KeycloakRoleSyncTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String ROLES = "/admin/realms/cce/clients/gw-id/roles";

  /** The client roles of cce-gateway in the fake Keycloak: name to description. */
  private final Map<String, String> roles = Collections.synchronizedMap(new LinkedHashMap<>());
  /** The admin calls the fake Keycloak got, as "METHOD path" (the token call is left out). */
  private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
  private volatile boolean keycloakDown;

  private HttpServer server;
  private Keycloak keycloak;

  @BeforeEach
  void startFakeKeycloak() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", this::answer);
    server.start();
    keycloak =
        KeycloakRoleSyncConfig.newClient(
            new KeycloakRoleSyncProperties(
                true,
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "cce",
                "gateway-role-sync",
                "secret",
                "cce-gateway"));
  }

  @AfterEach
  void stop() {
    keycloak.close();
    server.stop(0);
  }

  @Test
  void makesTheClientRolesTheSameAsThePermissions() {
    roles.put("A", "GET /a");
    roles.put("B", "old description");
    roles.put("NOT_IN_THE_TABLE", "made by hand");

    sync().sync(permissions("A", "GET /a", "B", "POST /b", "C", "GET /c"));

    assertThat(roles).containsExactlyInAnyOrderEntriesOf(Map.of("A", "GET /a", "B", "POST /b", "C", "GET /c"));
    assertThat(calls)
        .contains("POST " + ROLES, "PUT " + ROLES + "/B", "DELETE " + ROLES + "/NOT_IN_THE_TABLE");
    assertThat(calls).noneMatch(c -> c.endsWith("/A"));
  }

  @Test
  void doesNotCallKeycloakWhenThePermissionsDidNotChange() {
    KeycloakRoleSync sync = sync();
    sync.sync(permissions("A", "GET /a"));
    calls.clear();

    sync.sync(permissions("A", "GET /a"));

    assertThat(calls).isEmpty();
  }

  @Test
  void callsKeycloakAgainWhenThePermissionsChange() {
    KeycloakRoleSync sync = sync();
    sync.sync(permissions("A", "GET /a"));

    sync.sync(permissions("A", "GET /a", "D", "DELETE /d"));

    assertThat(roles).containsEntry("D", "DELETE /d");
  }

  @Test
  void triesAgainOnTheNextRefreshWhenKeycloakFails() {
    KeycloakRoleSync sync = sync();
    keycloakDown = true;

    sync.sync(permissions("A", "GET /a"));
    assertThat(roles).isEmpty();

    keycloakDown = false;
    sync.sync(permissions("A", "GET /a"));
    assertThat(roles).containsEntry("A", "GET /a");
  }

  @Test
  void aMissingRolesClientIsLoggedNotThrown() {
    new KeycloakRoleSync(keycloak, "cce", "no-such-client").sync(permissions("A", "GET /a"));

    assertThat(roles).isEmpty();
  }

  @Test
  void theDescriptionListsTheRulesAndFitsKeycloaksLimit() {
    List<PermissionRule> many = new ArrayList<>();
    for (int i = 0; i < 40; i++) {
      many.add(rule("GET", "/v1/a-long-path-number-" + i + "/**"));
    }
    many.add(rule("POST", "/v1/a"));

    String description = KeycloakRoleSync.rolesFor(Map.of("A", many)).get("A");

    assertThat(description).hasSize(KeycloakRoleSync.MAX_DESCRIPTION_LENGTH).endsWith("...");
    assertThat(KeycloakRoleSync.rolesFor(Map.of("A", List.of(rule("POST", "/b"), rule("GET", "/a")))))
        .containsEntry("A", "GET /a, POST /b");
  }

  @Test
  void aRemovedPermissionDeletesItsRoleHoweverItWasCreated() {
    roles.put("FROM_THE_REALM_IMPORT", "GET /r");
    KeycloakRoleSync sync = sync();
    sync.sync(permissions("FROM_THE_REALM_IMPORT", "GET /r", "A", "GET /a", "B", "GET /b"));

    sync.sync(permissions("A", "GET /a"));

    assertThat(roles).containsOnlyKeys("A");
    assertThat(calls).contains("DELETE " + ROLES + "/B", "DELETE " + ROLES + "/FROM_THE_REALM_IMPORT");
  }

  @Test
  void noPermissionsIsNeverSynced() {
    KeycloakRoleSync sync = sync();
    sync.sync(permissions("A", "GET /a"));
    calls.clear();

    sync.sync(Map.of());

    assertThat(roles).containsKey("A");
    assertThat(calls).isEmpty();
  }

  private KeycloakRoleSync sync() {
    return new KeycloakRoleSync(keycloak, "cce", "cce-gateway");
  }

  /** Pairs of permission name and "METHOD uri", one rule each. */
  private static Map<String, List<PermissionRule>> permissions(String... nameAndRule) {
    Map<String, List<PermissionRule>> permissions = new LinkedHashMap<>();
    for (int i = 0; i < nameAndRule.length; i += 2) {
      String[] rule = nameAndRule[i + 1].split(" ");
      permissions.put(nameAndRule[i], List.of(rule(rule[0], rule[1])));
    }
    return permissions;
  }

  private static PermissionRule rule(String method, String uri) {
    PermissionRule rule = new PermissionRule();
    rule.setMethod(method);
    rule.setUri(uri);
    return rule;
  }

  private void answer(HttpExchange exchange) throws IOException {
    String method = exchange.getRequestMethod();
    String path = exchange.getRequestURI().getPath();
    String query = String.valueOf(exchange.getRequestURI().getQuery());
    if (path.equals("/realms/cce/protocol/openid-connect/token")) {
      respond(exchange, 200, "{\"access_token\":\"t\",\"expires_in\":300,\"token_type\":\"Bearer\"}");
      return;
    }
    calls.add(method + " " + path);
    if (keycloakDown) {
      respond(exchange, 503, "");
    } else if (method.equals("GET") && path.equals("/admin/realms/cce/clients")) {
      respond(
          exchange,
          200,
          query.contains("clientId=cce-gateway") ? "[{\"id\":\"gw-id\",\"clientId\":\"cce-gateway\"}]" : "[]");
    } else if (method.equals("GET") && path.equals(ROLES)) {
      StringBuilder list = new StringBuilder("[");
      synchronized (roles) {
        roles.forEach(
            (name, description) -> list.append(list.length() > 1 ? "," : "").append(role(name, description)));
      }
      respond(exchange, 200, list.append(']').toString());
    } else if (method.equals("POST") && path.equals(ROLES)) {
      JsonNode role = JSON.readTree(exchange.getRequestBody());
      roles.put(role.get("name").asString(), role.get("description").asString());
      exchange.getResponseHeaders().add("Location", "http://localhost" + ROLES + "/" + role.get("name").asString());
      respond(exchange, 201, "");
    } else if (path.startsWith(ROLES + "/")) {
      String name = path.substring(ROLES.length() + 1);
      if (method.equals("GET")) {
        respond(exchange, 200, role(name, roles.get(name)));
      } else if (method.equals("DELETE")) {
        roles.remove(name);
        respond(exchange, 204, "");
      } else {
        roles.put(name, JSON.readTree(exchange.getRequestBody()).get("description").asString());
        respond(exchange, 204, "");
      }
    } else {
      respond(exchange, 404, "");
    }
  }

  private static String role(String name, String description) {
    return JSON.writeValueAsString(Map.of("name", name, "description", description, "clientRole", true));
  }

  private static void respond(HttpExchange exchange, int status, String body) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json");
    exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
    if (bytes.length > 0) {
      exchange.getResponseBody().write(bytes);
    }
    exchange.close();
  }
}
