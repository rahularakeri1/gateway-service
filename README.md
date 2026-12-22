# Gateway Service

The front door to the CCE services. Built on Spring Cloud Gateway, it:

- routes each request to the right service;
- checks the caller's Keycloak login (Bearer token, or Basic credentials it swaps for a token);
- checks that the caller's role allows the request, using the permissions in the
  `api_permissions` table (read every 5 minutes);
- keeps the Keycloak roles the same as those permissions, once it has its Keycloak client secret.

**Full documentation: [docs/](docs/README.md).**

## Quick facts

| | |
| --- | --- |
| Port | `8090` |
| Keycloak | realm `cce`, client `cce-gateway` |
| Permissions | PostgreSQL table `api_permissions` |
| Needs at startup | A database connection |
| Java / Spring | Java 21, Spring Boot 4.2, Spring Cloud Gateway 5.1 (WebFlux) |

## Quick start

```bash
./gradlew build                 # compile and run the tests
./gradlew bootRun               # run locally (needs PostgreSQL; see docs/configuration.md)
docker build -t gateway-service .   # after ./gradlew bootJar
```

Health check: `http://localhost:8090/actuator/health`

## Documentation

| Document | Topic |
| --- | --- |
| [Overview](docs/overview.md) | What the gateway does, step by step; the code |
| [Authentication](docs/authentication.md) | Token checks, Basic login, 401 answers |
| [Permissions](docs/permissions.md) | The `api_permissions` table, matching, refresh, 403 answers |
| [Keycloak role sync](docs/keycloak-role-sync.md) | Keeping the Keycloak roles the same as the permissions |
| [Configuration](docs/configuration.md) | Every setting and its default |
| [Operations](docs/operations.md) | Running, health, logs, troubleshooting, upgrade notes |
| [Development](docs/development.md) | Build, tests, code layout, dependencies, CI |
</content>
</invoke>
