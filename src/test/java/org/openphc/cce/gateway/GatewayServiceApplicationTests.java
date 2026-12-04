package org.openphc.cce.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

// The gateway needs a database to start; the test uses an in-memory one.
@AutoConfigureTestDatabase
@SpringBootTest(properties = {"spring.sql.init.mode=always", "spring.sql.init.schema-locations=classpath:test-permissions.sql"})
class GatewayServiceApplicationTests {

  @Autowired HealthContributorRegistry healthContributors;
  @Autowired Environment environment;

  @Test
  void contextLoads() {}

  // The permissions are checked against the same client roles the Keycloak role sync manages.
  @Test
  void rolesAreReadFromTheClientRolesTheRoleSyncManages() {
    assertThat(environment.getProperty("jwt.roles-claim-path")).isEqualTo("resource_access.cce-gateway.roles");
  }

  // A database outage must not make the health DOWN: Kubernetes would restart a gateway that is
  // still serving, and the new pod would not start without the database.
  @Test
  void databaseIsNotPartOfHealth() {
    assertThat(healthContributors.getContributor("db")).isNull();
  }
}
