package org.openphc.cce.gateway.config;

import jakarta.ws.rs.client.ClientBuilder;
import java.util.concurrent.TimeUnit;
import org.keycloak.OAuth2Constants;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.KeycloakBuilder;
import org.keycloak.admin.client.jackson3.JacksonProvider3;
import org.openphc.cce.gateway.service.KeycloakRoleSync;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * The Keycloak role sync. On unless {@code keycloak.role-sync.enabled} is false; without a client
 * secret it stays inactive.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty(name = "keycloak.role-sync.enabled", matchIfMissing = true)
@EnableConfigurationProperties(KeycloakRoleSyncProperties.class)
public class KeycloakRoleSyncConfig {

  private static final Logger logger = LoggerFactory.getLogger(KeycloakRoleSyncConfig.class);

  // The sync runs on the same thread as the permission refresh, so a Keycloak that does not answer
  // must not hold that thread.
  private static final int CONNECT_TIMEOUT_SECONDS = 5;
  private static final int READ_TIMEOUT_SECONDS = 30;

  /**
   * The role sync. Without a client secret it stays off (with a warning) rather than stopping the
   * gateway: a deployment may turn the sync on before its secret exists.
   */
  @Bean
  KeycloakRoleSync keycloakRoleSync(KeycloakRoleSyncProperties properties) {
    if (!StringUtils.hasText(properties.clientSecret())) {
      logger.warn(
          "The Keycloak role sync is on, but KEYCLOAK_ROLE_SYNC_CLIENT_SECRET is empty: the Keycloak roles are not synced."
              + " Set the secret, or KEYCLOAK_ROLE_SYNC_ENABLED=false.");
      return KeycloakRoleSync.off();
    }
    return new KeycloakRoleSync(newClient(properties), properties.realm(), properties.rolesClient());
  }

  /** A Keycloak admin client that logs in as the service account of {@code client-id}. */
  public static Keycloak newClient(KeycloakRoleSyncProperties properties) {
    return KeycloakBuilder.builder()
        .serverUrl(properties.serverUrl())
        .realm(properties.realm())
        .clientId(properties.clientId())
        .clientSecret(properties.clientSecret())
        .grantType(OAuth2Constants.CLIENT_CREDENTIALS)
        .resteasyClient(
            ClientBuilder.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .register(new JacksonProvider3(), 100)
                .build())
        .build();
  }
}
