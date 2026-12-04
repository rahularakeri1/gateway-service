package org.openphc.cce.gateway.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/**
 * A row of the {@code api_permissions} table: a permission name allows one HTTP method on one URI
 * pattern. The gateway only reads the table, and only these columns.
 */
@Entity
@Immutable
@Table(name = "api_permissions")
public class ApiPermission {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "permission_name")
  private String permissionName;

  @Column(name = "http_method")
  private String httpMethod;

  @Column(name = "uri_pattern")
  private String uriPattern;

  protected ApiPermission() {}

  public ApiPermission(String permissionName, String httpMethod, String uriPattern) {
    this.permissionName = permissionName;
    this.httpMethod = httpMethod;
    this.uriPattern = uriPattern;
  }

  public Long getId() {
    return id;
  }

  public String getPermissionName() {
    return permissionName;
  }

  public String getHttpMethod() {
    return httpMethod;
  }

  public String getUriPattern() {
    return uriPattern;
  }
}
