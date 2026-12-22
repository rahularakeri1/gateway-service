package org.openphc.cce.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openphc.cce.gateway.security.PermissionConfig.PermissionRule;
import org.openphc.cce.gateway.service.KeycloakRoleSync;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class KeycloakRoleSyncConfigTest {

  private final ApplicationContextRunner context =
      new ApplicationContextRunner().withUserConfiguration(KeycloakRoleSyncConfig.class);

  @Test
  void onByDefault() {
    context.run(c -> assertThat(c).hasNotFailed().hasSingleBean(KeycloakRoleSync.class));
  }

  @Test
  void offWhenTurnedOff() {
    context
        .withPropertyValues("keycloak.role-sync.enabled=false")
        .run(c -> assertThat(c).doesNotHaveBean(KeycloakRoleSync.class));
  }

  @Test
  void onWithoutASecretStartsWithAWarningAndDoesNothing(CapturedOutput output) {
    context
        .withPropertyValues("keycloak.role-sync.enabled=true", "keycloak.role-sync.server-url=http://127.0.0.1:9")
        .run(
            c -> {
              assertThat(c).hasNotFailed().hasSingleBean(KeycloakRoleSync.class);
              // Nothing listens on port 9: a sync that is off must not even try to call it.
              c.getBean(KeycloakRoleSync.class).sync(Map.of("A", List.of(new PermissionRule())));
            });
    assertThat(output).contains("KEYCLOAK_ROLE_SYNC_CLIENT_SECRET is empty").doesNotContain("Could not update");
  }

  @Test
  void onWithASecretBuildsTheSync() {
    context
        .withPropertyValues(
            "keycloak.role-sync.enabled=true",
            "keycloak.role-sync.server-url=http://127.0.0.1:9",
            "keycloak.role-sync.realm=cce",
            "keycloak.role-sync.client-id=gateway-role-sync",
            "keycloak.role-sync.client-secret=secret",
            "keycloak.role-sync.roles-client=cce-gateway")
        .run(c -> assertThat(c).hasNotFailed().hasSingleBean(KeycloakRoleSync.class));
  }
}
