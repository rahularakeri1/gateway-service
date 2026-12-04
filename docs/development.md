# Development

## Tools

- Java 21
- The Gradle wrapper in the repository (`./gradlew`, Gradle 9)
- Docker, to build the image

## Build and test

```bash
./gradlew build      # compile, run all tests, build the jars
./gradlew test       # tests only
./gradlew bootJar    # the runnable jar: build/libs/gateway-service-0.0.1-SNAPSHOT.jar
```

The tests need no outside services:

- Database tests use an in-memory H2 database.
- Token tests sign real tokens with RSA and EC keys, and serve the keys from a small local server.
- Role sync tests run the real Keycloak admin client against a small local server that answers like
  Keycloak's admin API.

## Main versions

| Part | Version |
| --- | --- |
| Spring Boot | 4.2 (Spring Framework 7.1) |
| Spring Cloud | 2026.0 (Spring Cloud Gateway 5.1, WebFlux server) |
| Database access | Spring Data JPA (Hibernate 7), PostgreSQL driver |
| Token checks | Spring Security's JWT library (`spring-security-oauth2-jose`, Nimbus), without Spring Security's web setup |
| Keycloak admin | `keycloak-admin-client-jackson3` 26.8.1 |
| JSON | Jackson 3, with Jackson 3's defaults |
| Tests | JUnit 6, AssertJ, Mockito, H2 |

## Package layout

```
org.openphc.cce.gateway
├── GatewayServiceApplication      starts the app; turns on the timer
├── config                         settings classes, Keycloak admin client, WebClient
├── constants                      header names, messages, public paths
├── exception                      GatewayBusinessException, the error handler
├── model                          ApiPermission (one row of api_permissions)
├── repository                     ApiPermissionRepository (read only)
├── security                       route filter, token checks, permission checks, Basic login
└── service                        permission loading and refresh, Keycloak role sync
```

See [Overview → The code](overview.md#the-code) for what each class does.

## Notes on the code

- **Blocking work off the request threads.** The gateway runs on Netty (reactive). The database
  reads and Keycloak calls are blocking, so they run on the timer's thread, never on a request
  thread.
- **Permissions in memory.** `PermissionConfig` holds the permissions in a `volatile` map. The
  refresh builds a new map and swaps it in, so requests never see a half-loaded set.
- **One thread for the timer.** The refresh and the role sync run on Spring's scheduling thread,
  one at a time. `KeycloakRoleSync` relies on that.
- **Jackson 3's defaults** apply to the JSON the gateway reads and writes itself. Bodies it routes
  pass through unchanged.
  - The fields of a Java class are written sorted A-Z. The gateway's own answers (401, 403, errors)
    are built as text or maps, so this does not change them.
  - A `null` for a number or true/false field is refused (Jackson 2 turned it into 0 or false). So
    a Keycloak token answer with `"expires_in": null` would fail the Basic login. Keycloak always
    sends a number.
  - Extra content after the JSON is refused.

## Dependency notes

- **RESTEasy is pinned to 6.2.19.** The Keycloak admin client is built with RESTEasy 6.2. Its
  Jackson 3 provider asks for RESTEasy core 7, and Gradle would pick 7, which the 6.2 client cannot
  run on. `build.gradle` keeps all of RESTEasy on 6.2.19. Check this pin when you upgrade the
  Keycloak admin client.
- **Left out on purpose:** RESTEasy's multipart and XML providers (the role calls use JSON only),
  and Netty's native HTTP/3 codec (the gateway does not use HTTP/3).

## Add a check to the route filter

The checks live in `security.JwtValidationFilter.validateAuthorizeAndForward`. Keep this order:
token checks (401), then permission checks (403), then forward. Answer 401 or 403 with
`handleUnauthorized` or `handleForbidden`, so the body has the same shape as the others.

## Images and CI

| Workflow | When | Does |
| --- | --- | --- |
| `sonarqube.yml` | Pull requests; pushes to `main` and `release-*` | Build, tests, SonarQube analysis (check "Build and analyze") |
| `BuildAndPushGHCR.yml` | Push to `main` | Image `ghcr.io/openphc/gateway-service:latest` and `:vN`, then starts the deploy workflow in deploy-scripts |
| `BuildAndPushGHCR-release-2.1.0.yml` | Push to `release-2.1.0` | Image `:release-2.1.0-latest` and `:release-2.1.0-vN`; no deploy |
| `mirror-to-gitlab.yml` | Every push, and branch or tag delete | Mirrors the repository to the Rwanda MoH GitLab |
</content>
</invoke>
