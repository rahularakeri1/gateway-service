package org.openphc.cce.gateway.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openphc.cce.gateway.model.ApiPermission;
import org.openphc.cce.gateway.repository.ApiPermissionRepository;
import org.openphc.cce.gateway.security.PermissionConfig;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

@ExtendWith(MockitoExtension.class)
class DatabasePermissionLoaderServiceTest {

  @Mock private ApiPermissionRepository repository;
  @Mock private KeycloakRoleSync keycloakRoleSync;

  private PermissionConfig permissionConfig;
  private DatabasePermissionLoaderService loader;

  @BeforeEach
  void setUp() {
    permissionConfig = new PermissionConfig();
    permissionConfig.setEnabled(true);
    loader = new DatabasePermissionLoaderService(repository, permissionConfig, noKeycloakRoleSync());
  }

  @Test
  void startupLoadsThePermissions() {
    when(repository.findAllOrdered()).thenReturn(rows());

    loader.loadAtStartup();

    assertEquals(3, permissionConfig.getPermissionMappings().size());
  }

  @Test
  void startupWithAnEmptyTableStartsWithNoPermissions() {
    when(repository.findAllOrdered()).thenReturn(List.of());

    assertDoesNotThrow(loader::loadAtStartup);

    assertTrue(permissionConfig.getPermissionMappings().isEmpty());
  }

  @Test
  void startupWhenTheTableCannotBeReadStartsWithNoPermissions() {
    when(repository.findAllOrdered()).thenThrow(new RuntimeException("relation api_permissions does not exist"));

    assertDoesNotThrow(loader::loadAtStartup);

    assertTrue(permissionConfig.getPermissionMappings().isEmpty());
  }

  @Test
  void permissionsAddedAfterAnEmptyStartAreLoadedByTheRefresh() {
    when(repository.findAllOrdered()).thenReturn(List.of(), rows());
    loader.loadAtStartup();

    loader.refresh();

    assertEquals(3, permissionConfig.getPermissionMappings().size());
  }

  @Test
  void nothingIsLoadedWhenAuthorizationIsOff() {
    permissionConfig.setEnabled(false);

    loader.loadAtStartup();
    loader.refresh();

    verifyNoInteractions(repository);
  }

  @Test
  void refreshReplacesThePermissions() {
    when(repository.findAllOrdered()).thenReturn(rows(), List.of(row("NEW_PERMISSION", "GET", "/x")));
    loader.loadAtStartup();

    loader.refresh();

    assertEquals(Map.of("NEW_PERMISSION", 1),
        Map.of("NEW_PERMISSION", permissionConfig.getPermissionMappings().get("NEW_PERMISSION").size()));
    assertEquals(1, permissionConfig.getPermissionMappings().size());
  }

  @Test
  void refreshKeepsThePermissionsWhenTheReadFails() {
    when(repository.findAllOrdered()).thenReturn(rows()).thenThrow(new RuntimeException("database down"));
    loader.loadAtStartup();
    Map<String, List<PermissionConfig.PermissionRule>> loaded = permissionConfig.getPermissionMappings();

    loader.refresh();

    assertSame(loaded, permissionConfig.getPermissionMappings());
  }

  @Test
  void refreshKeepsThePermissionsWhenTheTableIsEmpty() {
    when(repository.findAllOrdered()).thenReturn(rows(), List.of());
    loader.loadAtStartup();
    Map<String, List<PermissionConfig.PermissionRule>> loaded = permissionConfig.getPermissionMappings();

    loader.refresh();

    assertSame(loaded, permissionConfig.getPermissionMappings());
  }

  @Test
  void refreshHandsThePermissionsToTheKeycloakRoleSync() {
    loader = new DatabasePermissionLoaderService(repository, permissionConfig, provider(keycloakRoleSync));
    when(repository.findAllOrdered()).thenReturn(rows());

    loader.refresh();

    verify(keycloakRoleSync).sync(permissionConfig.getPermissionMappings());
  }

  @Test
  void aFailedOrEmptyRefreshDoesNotTouchKeycloak() {
    loader = new DatabasePermissionLoaderService(repository, permissionConfig, provider(keycloakRoleSync));
    when(repository.findAllOrdered()).thenReturn(List.of()).thenThrow(new RuntimeException("database down"));

    loader.refresh();
    loader.refresh();

    verifyNoInteractions(keycloakRoleSync);
  }

  @Test
  void startupDoesNotWaitForKeycloak() {
    loader = new DatabasePermissionLoaderService(repository, permissionConfig, provider(keycloakRoleSync));
    when(repository.findAllOrdered()).thenReturn(rows());

    loader.loadAtStartup();

    verifyNoInteractions(keycloakRoleSync);
  }

  @Test
  void rowsAreGroupedByPermissionNameWithMethodAndUriKept() {
    Map<String, List<PermissionConfig.PermissionRule>> mappings = loader.convertToPermissionMappings(rows());

    assertEquals(3, mappings.size());
    List<PermissionConfig.PermissionRule> userRead = mappings.get("USER_READ");
    assertEquals(2, userRead.size());
    assertEquals("GET", userRead.get(0).getMethod());
    assertEquals("/admin/users/*", userRead.get(0).getUri());
    assertEquals("/admin/users", userRead.get(1).getUri());
    assertEquals("POST", mappings.get("USER_WRITE").get(0).getMethod());
    assertEquals(Map.of(), loader.convertToPermissionMappings(List.of()));
  }

  private static ObjectProvider<KeycloakRoleSync> noKeycloakRoleSync() {
    return new StaticListableBeanFactory().getBeanProvider(KeycloakRoleSync.class);
  }

  private static ObjectProvider<KeycloakRoleSync> provider(KeycloakRoleSync sync) {
    return new StaticListableBeanFactory(Map.of("keycloakRoleSync", sync)).getBeanProvider(KeycloakRoleSync.class);
  }

  private static List<ApiPermission> rows() {
    return List.of(
        row("USER_READ", "GET", "/admin/users/*"),
        row("USER_READ", "GET", "/admin/users"),
        row("USER_WRITE", "POST", "/admin/users"),
        row("USER_DELETE", "DELETE", "/admin/users/*"));
  }

  private static ApiPermission row(String name, String method, String uri) {
    return new ApiPermission(name, method, uri);
  }
}
