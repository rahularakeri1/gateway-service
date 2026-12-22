# Permissions

A permission says which requests a role may make: an HTTP method plus a path pattern. On a route
with the `JwtValidationFilter`, the gateway lets a request through only when one of the caller's
roles is a permission that matches it.

## The `api_permissions` table

Each row allows one method on one path pattern:

| Column | Meaning | Example |
| --- | --- | --- |
| `permission_name` | The role name. It must match a role in the caller's token. | `INSIGHTS_READ` |
| `http_method` | The HTTP method (upper or lower case) | `GET` |
| `uri_pattern` | A path pattern (see below) | `/v1/insights/**` |

The table may have more columns (`id`, `description`, `resource_category`, timestamps). The gateway
reads only these three.

A permission can have many rows. Example: `COMPLIANCE_WRITE` with one row for `POST
/v1/protocol/**` and one for `PUT /v1/protocol/**`.

**The gateway only reads the table.** It never adds, changes or deletes rows. The deploy scripts
create the table and fill it (`k8s/seeds/api_permissions.sql` in deploy-scripts).

## How a request is matched

1. The gateway reads the caller's roles from the token (by default `resource_access.cce-gateway.roles`).
2. For each role, it looks up the permission with the same name.
3. If one of that permission's rows has the request's method and a pattern that matches the
   request's path, the request is allowed.
4. Otherwise the answer is **403 Forbidden**.

The gateway checks the path as it is when the `JwtValidationFilter` runs. Put the
`JwtValidationFilter` first in a route (deploy-scripts does). Then it checks the path the caller
sent, before a filter such as `StripPrefix` changes it.

### Path patterns

Patterns use Ant style:

| Pattern | Matches | Does not match |
| --- | --- | --- |
| `/v1/events` | `/v1/events` | `/v1/events/1` |
| `/v1/events/*` | `/v1/events/1` | `/v1/events/1/notes` |
| `/v1/events/**` | `/v1/events`, `/v1/events/1`, `/v1/events/1/notes` | `/v1/other` |
| `/v1/*/summary` | `/v1/insights/summary` | `/v1/insights/x/summary` |

- `*` matches one path part.
- `**` matches any number of path parts, including none.

## Loading and refresh

The gateway keeps the permissions in memory. It reads the whole table:

- **at startup**, before it serves requests;
- **right after startup**, and then **every `PERMISSIONS_REFRESH_INTERVAL`** (default `5m`).

So a row you add, change or delete takes effect within that time. No restart is needed.

What happens when a read does not give permissions:

| Situation | At startup | Later (refresh) |
| --- | --- | --- |
| The table has rows | Loaded | Loaded; replaces the old set |
| The table is empty | Starts with none | Keeps the permissions it has |
| The table cannot be read (missing, or the database is down) | Starts with none | Keeps the permissions it has |

With no permissions at all, the gateway still runs. It answers 403 to every request that needs a
permission, and logs a warning on each read until rows exist. So you can start the gateway on a new
environment first, and add the permissions later.

The gateway still needs a **database connection** to start. See [Operations](operations.md).

## Add a permission

```sql
INSERT INTO api_permissions (permission_name, http_method, uri_pattern)
VALUES ('INSIGHTS_READ', 'GET', '/v1/insights/**');
```

Then:

1. Wait for the refresh (up to 5 minutes), or restart the gateway to apply it now.
2. Make sure the caller has the role `INSIGHTS_READ` on the `cce-gateway` client in Keycloak. With
   the [Keycloak role sync](keycloak-role-sync.md) on, the role is created for you; you only give it
   to users.

## Remove a permission

```sql
DELETE FROM api_permissions WHERE permission_name = 'HTTPBIN_READ';
```

- After the refresh, the gateway no longer allows those requests.
- With the role sync on, the role is deleted in Keycloak and taken from every user who has it.
- To remove only one path, delete only that row. The permission stays with its other rows.

## Turn the checks off

`AUTHORIZATION_ENABLED=false` turns the permission check off:

- The token is still checked (signature, issuer, audience, expiry).
- Every valid token may call every route.
- The permissions are not loaded, and the role sync does not run.

Use it only for local testing.

## Logs

| Log line | Meaning |
| --- | --- |
| `Loaded <n> permission names from the database` | Permissions loaded (at startup, or the first time after none) |
| `api_permissions is empty; ...` | The read found no rows. What follows says what the gateway does. |
| `Could not read api_permissions; ...` | The read failed. The cause follows in the log. |
| `Authorization granted: Permission '<name>' allows <method> <path>` | A request was allowed |
| `Authorization denied: No matching permission found for <method> <path> with permissions [...]` | 403: none of the caller's roles allows the request |
| `Authorization failed: No permission mappings configured` | 403: the gateway has no permissions yet |
| `Authorization failed: No permissions found for request ...` | 403: the token has no roles at the roles claim path |
</content>
</invoke>
