package org.openphc.cce.gateway.repository;

import java.util.List;
import org.openphc.cce.gateway.model.ApiPermission;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * Reads the {@code api_permissions} table (Spring Data JPA). The gateway never writes to it:
 * permissions are added with SQL, and the gateway picks them up on its next refresh.
 */
public interface ApiPermissionRepository extends Repository<ApiPermission, Long> {

  /** All permissions, ordered by permission name and HTTP method. Blocks while it reads. */
  @Query("SELECT p FROM ApiPermission p ORDER BY p.permissionName, p.httpMethod")
  List<ApiPermission> findAllOrdered();
}
