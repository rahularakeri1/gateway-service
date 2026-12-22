# Configuration

All settings are environment variables. Defaults are in `src/main/resources/application.yml`.
Any Spring setting can also be set this way (for example `SPRING_DATASOURCE_URL` for
`spring.datasource.url`).

## Server

| Setting | Default | Meaning |
| --- | --- | --- |
| `SERVER_PORT` | `8090` | The port the gateway listens on |

## Database

The gateway reads the permissions from PostgreSQL. It does not start without the database.

| Setting | Default | Meaning |
| --- | --- | --- |
| `POSTGRES_HOST` | `localhost` | Database host |
| `POSTGRES_PORT` | `5432` | Database port |
| `POSTGRES_DB` | `admin_service` | Database name |
| `SPRING_DATASOURCE_URL` | built from the three above | Full JDBC address. Wins over the three above. |
| `DATABASE_USERNAME` | `opensrp` | Database user |
| `DATABASE_PASSWORD` | `opensrp123` | Database password. Set a real one. |

The connection pool uses Spring Boot's defaults. The schema is never changed by the gateway.

## Routes

The gateway has **no routes of its own**. Each deployment sets them. A route has an id, a target
address, a path, and filters. Add the `JwtValidationFilter` to a route to require a login and a
permission.

Example from deploy-scripts:

```bash
# /v1/events/** goes to the collector; a login and a permission are needed
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_0_ID=cce-collector-service
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_0_URI=http://cce-collector-service:8080
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_0_PREDICATES_0=Path=/v1/events/**
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_0_FILTERS_0_NAME=JwtValidationFilter

# /v1/openhim-emitter-adaptor/inbound goes to the adaptor's /inbound
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_3_ID=openhim-emitter-adaptor
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_3_URI=http://openhim-emitter-adaptor:8082
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_3_PREDICATES_0=Path=/v1/openhim-emitter-adaptor/**
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_3_FILTERS_0_NAME=JwtValidationFilter
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_3_FILTERS_1_NAME=StripPrefix
SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_3_FILTERS_1_ARGS_PARTS=2
```

- Put the `JwtValidationFilter` first, so it checks the path the caller sent.
- The settings start with `spring.cloud.gateway.server.webflux`. The old `spring.cloud.gateway.*`
  names no longer work (since Spring Cloud Gateway 5).

## Browser access (CORS)

| Setting | Default | Meaning |
| --- | --- | --- |
| `ALLOWED_ORIGINS` | `http://localhost:3000` | The web addresses that may call the gateway from a browser, comma separated. Use real addresses, never `*`. |

Allowed methods: GET, POST, PUT, PATCH, DELETE, OPTIONS. All headers are allowed, and cookies are
allowed. Browsers keep the answer for an hour.

## Tokens

See [Authentication](authentication.md).

| Setting | Default | Meaning |
| --- | --- | --- |
| `JWT_ISSUER` | `http://localhost:8080/auth/realms/cce` | The realm address that issues the tokens. Must equal the token's `iss`. |
| `JWT_AUDIENCE` | `cce-gateway` | Must be in the token's `aud` |
| `JWT_ROLES_CLAIM_PATH` | `resource_access.<KEYCLOAK_ROLES_CLIENT_ID>.roles`, so `resource_access.cce-gateway.roles` | Where the caller's roles are in the token |

## Permissions

See [Permissions](permissions.md).

| Setting | Default | Meaning |
| --- | --- | --- |
| `AUTHORIZATION_ENABLED` | `true` | `false` turns the permission check off (tokens are still checked) |
| `PERMISSIONS_REFRESH_INTERVAL` | `5m` | How often the permissions are read again, e.g. `30s`, `5m`, `1h` |

## Keycloak role sync

See [Keycloak role sync](keycloak-role-sync.md).

| Setting | Default | Meaning |
| --- | --- | --- |
| `KEYCLOAK_ROLE_SYNC_ENABLED` | `true` | Keep the `cce-gateway` client roles the same as the permissions. `false` turns it off. |
| `KEYCLOAK_SERVER_URL` | `http://localhost:8080/auth` | Keycloak's base address |
| `KEYCLOAK_REALM` | `cce` | The realm |
| `KEYCLOAK_ROLE_SYNC_CLIENT_ID` | `gateway-role-sync` | The client the gateway logs in as |
| `KEYCLOAK_ROLE_SYNC_CLIENT_SECRET` | empty | That client's secret. Without it the sync does nothing (a warning at startup). |
| `KEYCLOAK_ROLES_CLIENT_ID` | `cce-gateway` | The client that holds the roles |

## Basic login

See [Authentication → Basic login](authentication.md#basic-login).

| Setting | Default | Meaning |
| --- | --- | --- |
| `BASIC_AUTH_ENABLED` | `false` | Accept `Authorization: Basic` |
| `BASIC_AUTH_TOKEN_URI` | `http://localhost:8080/auth/realms/cce/protocol/openid-connect/token` | Keycloak's token address |
| `BASIC_AUTH_CLIENT_ID` | `openhim-basic` | The client for the password grant |
| `BASIC_AUTH_CLIENT_SECRET` | empty | That client's secret |

## Management

| Setting | Default | Meaning |
| --- | --- | --- |
| `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` | `health,info` | The `/actuator` endpoints that are open |

Never add `gateway` to this list. That endpoint can read and change the routes without a login
(CVE-2025-41243, in Spring Cloud Gateway 4.3.0; fixed from 4.3.1, but keep it closed anyway).

## Settings no longer read

Older gateway versions read these. They can be removed from a deployment once it runs this version:

| Setting | Why |
| --- | --- |
| `PERMISSION_SYNC_ENABLED`, `KEYCLOAK_ADMIN_CLIENT_ID`, `KEYCLOAK_ADMIN_CLIENT_SECRET`, `KEYCLOAK_TARGET_REALM` | The old sync endpoint is gone; see [Keycloak role sync](keycloak-role-sync.md) |
| `LOAD_PERMISSIONS_FROM_DATABASE_ON_STARTUP` | Permissions are always loaded |
| `ADMIN_SERVICE_URI` | The gateway has no built-in routes |
| `DATABASE_URL` | The old `r2dbc:` address; use `SPRING_DATASOURCE_URL` or the `POSTGRES_*` settings |
</content>
</invoke>
