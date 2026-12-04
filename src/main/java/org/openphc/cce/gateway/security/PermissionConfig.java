package org.openphc.cce.gateway.security;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code authorization.*}: whether permission checks are on, and the permissions in memory (loaded
 * from the database by {@code DatabasePermissionLoaderService}).
 */
@ConfigurationProperties(prefix = "authorization")
public class PermissionConfig {

  private boolean enabled;
  /** Replaced as a whole on every refresh; volatile so request threads see the new map at once. */
  private volatile Map<String, List<PermissionRule>> permissionMappings = new HashMap<>();

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public Map<String, List<PermissionRule>> getPermissionMappings() {
    return permissionMappings;
  }

  public void setPermissionMappings(Map<String, List<PermissionRule>> permissionMappings) {
    this.permissionMappings = permissionMappings;
  }

  public static class PermissionRule {
    private String method;
    private String uri;

    public String getMethod() {
      return method;
    }

    public void setMethod(String method) {
      this.method = method;
    }

    public String getUri() {
      return uri;
    }

    public void setUri(String uri) {
      this.uri = uri;
    }
  }
}
