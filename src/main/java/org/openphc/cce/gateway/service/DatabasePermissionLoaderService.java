package org.openphc.cce.gateway.service;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

import jakarta.annotation.PostConstruct;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.openphc.cce.gateway.model.ApiPermission;
import org.openphc.cce.gateway.repository.ApiPermissionRepository;
import org.openphc.cce.gateway.security.PermissionConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Keeps the gateway's permissions (the {@code api_permissions} table) in memory.
 *
 * <ul>
 *   <li>At startup, right after it, and then every {@code authorization.refresh-interval} (default 5
 *       minutes), it loads them. So rows added with SQL take effect within that time, without a
 *       restart.
 *   <li>A failed or empty read keeps the permissions it already has. At startup that is none: the
 *       gateway starts, refuses every request that needs a permission, and logs a warning on each
 *       read until rows are added. This lets a new environment start the gateway first and add the
 *       permissions later.
 *   <li>After each refresh that loaded permissions it hands them to the {@link KeycloakRoleSync},
 *       when that is on ({@code keycloak.role-sync.enabled}), so each permission is a role in
 *       Keycloak.
 * </ul>
 *
 * <p>When authorization is off ({@code authorization.enabled=false}) nothing is loaded.
 */
@Service
public class DatabasePermissionLoaderService {

  private static final Logger logger = LoggerFactory.getLogger(DatabasePermissionLoaderService.class);

  private final ApiPermissionRepository permissionRepository;
  private final PermissionConfig permissionConfig;
  private final ObjectProvider<KeycloakRoleSync> keycloakRoleSync;

  public DatabasePermissionLoaderService(
      ApiPermissionRepository permissionRepository,
      PermissionConfig permissionConfig,
      ObjectProvider<KeycloakRoleSync> keycloakRoleSync) {
    this.permissionRepository = permissionRepository;
    this.permissionConfig = permissionConfig;
    this.keycloakRoleSync = keycloakRoleSync;
  }

  /** Loads the permissions before the gateway serves requests. */
  @PostConstruct
  void loadAtStartup() {
    if (!permissionConfig.isEnabled()) {
      logger.info("Authorization is off, so permissions are not loaded.");
      return;
    }
    load();
  }

  // No initial delay: the first refresh runs right after startup, so the Keycloak roles are synced
  // without holding up the startup.
  @Scheduled(fixedDelayString = "${authorization.refresh-interval:5m}")
  void refresh() {
    if (!permissionConfig.isEnabled()) {
      return;
    }
    load().ifPresent(mappings -> keycloakRoleSync.ifAvailable(sync -> sync.sync(mappings)));
  }

  /**
   * Reads the permissions and, when there are any, uses them. Returns them, or empty when the read
   * failed or found no rows (the permissions already loaded are then kept).
   */
  private Optional<Map<String, List<PermissionConfig.PermissionRule>>> load() {
    boolean hadNone = permissionConfig.getPermissionMappings().isEmpty();
    String keeping =
        hadNone
            ? "the gateway refuses every request that needs a permission until rows are added"
            : "keeping the permissions already loaded";
    try {
      Map<String, List<PermissionConfig.PermissionRule>> mappings = readPermissions();
      if (mappings.isEmpty()) {
        logger.warn("api_permissions is empty; {}", keeping);
        return Optional.empty();
      }
      permissionConfig.setPermissionMappings(mappings);
      if (hadNone) {
        logger.info("Loaded {} permission names from the database", mappings.size());
      } else {
        logger.debug("Refreshed {} permission names from the database", mappings.size());
      }
      return Optional.of(mappings);
    } catch (RuntimeException e) {
      logger.error("Could not read api_permissions; {}", keeping, e);
      return Optional.empty();
    }
  }

  private Map<String, List<PermissionConfig.PermissionRule>> readPermissions() {
    return convertToPermissionMappings(permissionRepository.findAllOrdered());
  }

  /** Groups the rows by permission name; each row becomes one rule (HTTP method + URI pattern). */
  Map<String, List<PermissionConfig.PermissionRule>> convertToPermissionMappings(
      List<ApiPermission> apiPermissions) {
    return apiPermissions.stream()
        .collect(groupingBy(ApiPermission::getPermissionName, mapping(this::toRule, toList())));
  }

  private PermissionConfig.PermissionRule toRule(ApiPermission apiPermission) {
    PermissionConfig.PermissionRule rule = new PermissionConfig.PermissionRule();
    rule.setMethod(apiPermission.getHttpMethod());
    rule.setUri(apiPermission.getUriPattern());
    return rule;
  }
}
