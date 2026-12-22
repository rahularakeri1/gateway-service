# Operations

## Run it

### On your machine

You need PostgreSQL with the `api_permissions` table (it may be empty) and, for logins, Keycloak.

```bash
./gradlew bootRun
```

Settings come from environment variables; see [Configuration](configuration.md).

### With Docker

```bash
./gradlew bootJar
docker build -t gateway-service .
docker run -p 8090:8090 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://db-host:5432/ccedb \
  -e DATABASE_USERNAME=... -e DATABASE_PASSWORD=... \
  -e JWT_ISSUER=https://cce.example.org/auth/realms/cce \
  -e SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_0_ID=collector \
  -e SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_0_URI=http://collector:8080 \
  -e SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_0_PREDICATES_0=Path=/v1/events/** \
  -e SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_ROUTES_0_FILTERS_0_NAME=JwtValidationFilter \
  gateway-service
```

The image runs as a non-root user (uid 1001) on port 8090. Its Docker health check calls
`/actuator/health`.

### In Kubernetes

deploy-scripts has the manifest: `k8s/base/services/gateway-service.yaml`. It sets the routes, the
token settings and the role sync. Secrets (database password, role sync secret, Basic login secret)
come from the `cce-secrets` Secret.

## Startup

| Situation | What happens |
| --- | --- |
| No database connection | The gateway stops (exit code 1). Kubernetes restarts it until the database is there. |
| Database up, `api_permissions` empty or missing | It starts. Every request that needs a permission gets 403 until rows are added. |
| Database up, permissions present | It starts and logs `Loaded <n> permission names from the database`. |
| Keycloak not up yet | It starts. Token checks fail (401) until it can fetch the realm's keys. The role sync retries. |

## Health

- `GET /actuator/health` → `{"status":"UP","groups":["liveness","readiness"]}`
- `GET /actuator/info`

**The database is not part of the health status.** The gateway needs the database only at startup
and for the refresh. While the database is down, the gateway keeps its permissions and serves on. If
the health went DOWN, Kubernetes would restart a gateway that still works, and the new pod would not
start without the database.

The actuator has no login. Keep `/actuator` reachable only inside the cluster; do not route it at the
ingress. Never open the `gateway` actuator endpoint (see [Configuration](configuration.md#management)).

## Logs

The gateway logs to the console. Useful lines:

| Line | Meaning |
| --- | --- |
| `Loaded <n> permission names from the database` | Permissions loaded |
| `api_permissions is empty; ...` / `Could not read api_permissions; ...` | The refresh found nothing, or failed |
| `Authorization granted: ...` / `Authorization denied: ...` | A request's permission check |
| `Error validating token` | A token check failed; the cause follows |
| `Keycloak token exchange failed for user '<name>'` | Basic login: Keycloak refused |
| `Request failed [errorId=<id>]` | A 5xx answer; the full error follows. The caller got the same id. |
| `Keycloak roles of cce-gateway checked against ...` | A role sync finished |
| `Could not update the Keycloak roles of cce-gateway; ...` | A role sync failed; it will retry |

## Troubleshooting

### 401 `Missing or invalid Authorization header`

The request has no `Authorization` header, or it is not `Bearer ...` or `Basic ...`.

### 401 `Invalid or expired token`

Look at `Error validating token` in the gateway's log. Common causes:

| Cause in the log | Fix |
| --- | --- |
| `The iss claim is not valid` | `JWT_ISSUER` must equal the token's `iss` exactly: same scheme, host, port and path. |
| `The aud claim is not valid` | The token has no `aud=cce-gateway`. Give the caller's client the `gateway-audience` client scope. |
| `Jwt expired at ...` | Get a new token. Also check the clocks of the machines. |
| `Couldn't retrieve remote JWK set` / connection errors | The gateway cannot reach `<JWT_ISSUER>/protocol/openid-connect/certs`. Check DNS, the host alias, and the network. |

Decode a token to see its claims (it is not secret once issued, but do not paste it in public
places):

```bash
echo "$TOKEN" | cut -d. -f2 | tr '_-' '/+' | base64 -d 2>/dev/null; echo
```

### 403 `Access denied: Insufficient permissions`

The token is valid, but no role allows this method and path.

1. Find the `Authorization denied: ... with permissions [...]` line. It lists the caller's roles.
2. **The list is empty?** The roles are not where `JWT_ROLES_CLAIM_PATH` looks. The default is
   `resource_access.cce-gateway.roles`: the caller needs **client roles of `cce-gateway`**, not
   realm roles.
3. **The list has roles?** Check that one of them has a row in `api_permissions` with this method
   and a pattern that matches the path:
   ```sql
   SELECT * FROM api_permissions WHERE permission_name IN ('ROLE_A', 'ROLE_B');
   ```
4. **The row was just added?** Wait for the refresh (`PERMISSIONS_REFRESH_INTERVAL`), or restart the
   gateway.
5. **`No permission mappings configured`?** The gateway has no permissions at all: the table is
   empty or cannot be read.

### 5xx answers

A 5xx answer does not show the internal error, because it can name hosts or addresses. It has an
error id instead:

```json
{"message":"Internal server error","status":500,"errorId":"77998bff-9af8-4030-ae09-b84279f988b4"}
```

Search the gateway's log for that id. The line `Request failed [errorId=...]` is followed by the
full error, for example a failed host lookup or a refused connection to the service behind the
route.

- An error that has its own status keeps it, with the standard text. Example: `504 Gateway Timeout`
  when the service does not answer in time.
- A 4xx answer from such an error has no error id; the log has a warning with the details.

### Basic login fails

- `Basic authentication is not enabled`: set `BASIC_AUTH_ENABLED=true`.
- `Failed to exchange Basic credentials for a token`: Keycloak refused. Check the user's password,
  the client's secret, that the client has direct access grants on, and that the user's profile is
  complete (Keycloak 26 refuses a password grant for a user without first name, last name and email:
  "Account is not fully set up").

### A permission's role does not appear in Keycloak

See [Keycloak role sync → Logs](keycloak-role-sync.md#logs). Check that the sync is on, that the
secret is set, and that the service account has `view-clients` and `manage-clients`.

## Upgrade notes

### The Keycloak client is now `cce-gateway`

The gateway's Keycloak client was called `gateway-service`. It is now `cce-gateway`:

- tokens must have `aud=cce-gateway`;
- roles are read from `resource_access.cce-gateway.roles`.

The realm must change at the same time. In deploy-scripts, `keycloak-cce-gateway-client.sh` (run by
`06-seed.sh`) renames the client in an existing realm and moves the audience mapper. Users keep
their roles: Keycloak keeps role assignments on the client's internal id, not on its name.

The service itself (Kubernetes deployment, image, application name) is still `gateway-service`.

### Settings no longer read

See [Configuration → Settings no longer read](configuration.md#settings-no-longer-read).
</content>
</invoke>
