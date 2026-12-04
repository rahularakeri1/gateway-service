package org.openphc.cce.gateway.repository;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.openphc.cce.gateway.model.ApiPermission;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

/** The entity mapping and the ordered query, on H2 with a table made from the entity. */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
class ApiPermissionRepositoryTest {

  @Autowired private ApiPermissionRepository repository;
  @Autowired private TestEntityManager entityManager;

  @Test
  void readsEveryRowOrderedByNameAndMethod() {
    entityManager.persist(new ApiPermission("USER_WRITE", "POST", "/api/users/**"));
    entityManager.persist(new ApiPermission("USER_READ", "GET", "/api/users/**"));
    ApiPermission delete = entityManager.persistFlushFind(new ApiPermission("USER_READ", "DELETE", "/api/users/{id}"));

    List<ApiPermission> permissions = repository.findAllOrdered();

    assertEquals(List.of("USER_READ:DELETE", "USER_READ:GET", "USER_WRITE:POST"),
        permissions.stream().map(p -> p.getPermissionName() + ":" + p.getHttpMethod()).toList());
    assertEquals(delete.getId(), permissions.get(0).getId());
    assertEquals("/api/users/{id}", permissions.get(0).getUriPattern());
  }

  @Test
  void anEmptyTableGivesNoPermissions() {
    assertEquals(List.of(), repository.findAllOrdered());
  }
}
