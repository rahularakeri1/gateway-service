package org.openphc.cce.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for {@link org.openphc.cce.gateway.service.KeycloakRoleSync} ({@code keycloak.role-sync}).
 *
 * @param enabled turns the role sync on
 * @param serverUrl Keycloak's base URL, e.g. {@code http://keycloak:8080/auth}
 * @param realm the realm that holds both the service account and the roles
 * @param clientId the client whose service account the gateway logs in as
 * @param clientSecret that client's secret
 * @param rolesClient the client that holds the roles: the gateway reads its roles from the token
 *     claim {@code resource_access.<rolesClient>.roles}
 */
@ConfigurationProperties("keycloak.role-sync")
public record KeycloakRoleSyncProperties(
    boolean enabled,
    String serverUrl,
    String realm,
    String clientId,
    String clientSecret,
    String rolesClient) {}
