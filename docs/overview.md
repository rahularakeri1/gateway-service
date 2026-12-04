# Overview

## What the gateway does

The gateway sits between the callers and the CCE services. Callers are, for example, the Insights
UI, the emitter adaptors and outside systems such as OpenHIM.

For each request it:

1. **Finds the route** by the request's path, for example `/v1/events/**` to the collector.
2. **Checks the login**, if the route has the `JwtValidationFilter`:
   - a Keycloak access token (Bearer), or
   - Basic credentials, which it swaps for a token (if Basic login is on).
3. **Checks the permission**: one of the caller's roles must allow this method and path.
4. **Forwards** the request, with the caller's name and token added as headers.

Besides, in the background, it:

- **reads the permissions** from the database at startup and every 5 minutes;
- **keeps the Keycloak roles** the same as the permissions (the role sync: on by default, active once
  its Keycloak client secret is set).

## A request, step by step

```
caller ──► gateway :8090
             │
             ├─ route found by path? ── no ──► 404
             │
             ├─ route has JwtValidationFilter? ── no ──► forward
             │
             ├─ public path (/actuator, /health, /info, /public, /)? ── yes ──► forward
             │
             ├─ Authorization: Basic ...  ──► swap for a token at Keycloak (cached)
             │  Authorization: Bearer ... ──► use the token
             │  anything else             ──► 401
             │
             ├─ token valid? (signature, issuer, audience, expiry) ── no ──► 401
             │
             ├─ a role allows this method + path? ── no ──► 403
             │
             └─ forward, with X-User-Name and X-Auth-Token
```

## In the background

```
every 5 minutes (and right after startup)
   │
   ├─ read api_permissions ── empty or failed ──► keep the permissions already in memory
   │
   ├─ replace the permissions in memory
   │
   └─ role sync active (secret set), and permissions changed?
         └─ read the cce-gateway client roles in Keycloak
            create missing ones, update changed descriptions, delete extra ones
```

## What the gateway needs

| Needs | At startup | While running |
| --- | --- | --- |
| PostgreSQL | **Yes**: it does not start without a connection | Only for the refresh. If it is down, the gateway keeps its permissions and serves on. |
| The `api_permissions` rows | No: it starts with none and answers 403 until they exist | Read every refresh |
| Keycloak | No | To check tokens (it fetches the realm's keys), for Basic login, and for the role sync |
| The services behind the routes | No | To forward requests |

## The code

All code is in the package `org.openphc.cce.gateway`.

| Class | Job |
| --- | --- |
| `GatewayServiceApplication` | Starts the app and turns on the timer for the refresh |
| `security.JwtValidationFilter` | The route filter: login, permission, forward |
| `security.JwtUtil` | Checks tokens; reads the roles and the user name from them |
| `security.AuthorizationService` | Decides if the caller's roles allow a method and path |
| `security.PermissionConfig` | Holds the permissions in memory; the `authorization.enabled` setting |
| `security.BasicAuthTokenService` | Swaps Basic credentials for a token, and caches the tokens |
| `service.DatabasePermissionLoaderService` | Reads the permissions at startup and on each refresh |
| `service.KeycloakRoleSync` | Keeps the Keycloak client roles the same as the permissions |
| `repository.ApiPermissionRepository` | Reads `api_permissions` (read only) |
| `model.ApiPermission` | One row of `api_permissions` |
| `config.KeycloakRoleSyncConfig` | Builds the role sync and its Keycloak admin client |
| `config.BasicAuthConfig`, `config.KeycloakRoleSyncProperties` | Settings |
| `config.WebClientConfig` | The HTTP client for Keycloak's token address |
| `exception.GlobalExceptionHandler` | Turns unexpected errors into JSON answers |

## What the gateway does not do

- It does not create or change permissions. They are added with SQL.
- It does not manage users. Users and their roles are managed in Keycloak.
- It does not change request or response bodies.
- It has no routes of its own. Each deployment sets them.
</content>
</invoke>
