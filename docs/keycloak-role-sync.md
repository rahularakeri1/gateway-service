# Keycloak role sync

A permission works only for a caller who has a Keycloak role with the same name: a **client role of
`cce-gateway`** in realm `cce` (not a realm role). The role sync keeps these roles the same as the
permission names in `api_permissions`:

- A new permission becomes a role, so it can be given to users right away.
- A removed permission's role is deleted.

It is on by default, but does nothing until it has a Keycloak client secret
(`KEYCLOAK_ROLE_SYNC_CLIENT_SECRET`). Without the secret, the gateway logs a warning at startup.
To turn it off, set `KEYCLOAK_ROLE_SYNC_ENABLED=false`.

## What it does

After each [permission refresh](permissions.md#loading-and-refresh) (right after startup, then every
5 minutes):

1. **Has anything changed?** It compares the permissions with those of its last successful sync. If
   nothing changed, it stops here and does not call Keycloak.
2. **It reads** the `cce-gateway` client roles from Keycloak.
3. **It creates** a role for each permission that has none.
4. **It updates** a role's description when it changed. The description lists the permission's
   methods and paths, for example `GET /v1/insights/**, POST /v1/insights/query/**`. So you can see
   what a role allows when you give it to a user.
5. **It deletes** every `cce-gateway` client role whose name is not a permission. It does not matter
   how the role was made: by the sync, by the realm import, or by hand.

Example: the table has `A` and `B`, Keycloak has `B` and `X`.

| Role | Action |
| --- | --- |
| `A` | created |
| `B` | kept (description updated if it changed) |
| `X` | deleted |

## Safety rules

- **Deleting a role takes it from everyone.** Keycloak removes a deleted role from every user and
  group that has it. Adding the permission back creates a new, empty role.
- **An empty table deletes nothing.** If the table is empty or cannot be read, the sync does not run.
- **Only `cce-gateway` client roles are touched.** Realm roles and other clients' roles are never
  changed.
- **Keep a row for each role you need.** A `cce-gateway` role made by hand, with no row in the
  table, is deleted on the next sync.
- **Failures are retried.** If Keycloak cannot be reached or refuses, the gateway logs an error and
  tries again after the next refresh. The gateway keeps serving. Calls to Keycloak time out after
  5 seconds (connect) and 30 seconds (read).

## Setup

The gateway logs in to Keycloak as a **service account**: a client with its own secret.

### 1. Create the client

In realm `cce`, create a client:

- Client ID: `gateway-role-sync`
- Client authentication: on
- Service accounts roles: on
- Standard flow, direct access grants: off

### 2. Give it rights

In the client's **Service accounts roles** tab, assign these roles of the `realm-management`
client:

- `view-clients`: to find `cce-gateway` and read its roles
- `manage-clients`: to create, update and delete them

Nothing more is needed.

### 3. Turn it on in the gateway

```bash
KEYCLOAK_SERVER_URL=http://keycloak:8080/auth
KEYCLOAK_REALM=cce
KEYCLOAK_ROLE_SYNC_CLIENT_ID=gateway-role-sync
KEYCLOAK_ROLE_SYNC_CLIENT_SECRET=<the client's secret>
KEYCLOAK_ROLES_CLIENT_ID=cce-gateway
```

The sync is on by default (`KEYCLOAK_ROLE_SYNC_ENABLED=true`). If the secret is empty, the gateway
still starts. It logs a warning and does not sync.

In deploy-scripts, steps 1 and 2 are done by `one-click-installer/lib/keycloak-gateway-role-sync.sh`
(run by `06-seed.sh`), with the secret from Infisical (`GATEWAY_ROLE_SYNC_CLIENT_SECRET`). The
gateway manifest sets step 3.

## Settings

| Setting | Default | Meaning |
| --- | --- | --- |
| `KEYCLOAK_ROLE_SYNC_ENABLED` | `true` | `false` turns the sync off |
| `KEYCLOAK_SERVER_URL` | `http://localhost:8080/auth` | Keycloak's base address |
| `KEYCLOAK_REALM` | `cce` | The realm of the roles and of the service account |
| `KEYCLOAK_ROLE_SYNC_CLIENT_ID` | `gateway-role-sync` | The client the gateway logs in as |
| `KEYCLOAK_ROLE_SYNC_CLIENT_SECRET` | empty | That client's secret. Without it the sync does nothing. |
| `KEYCLOAK_ROLES_CLIENT_ID` | `cce-gateway` | The client whose roles are kept the same as the permissions |

`KEYCLOAK_ROLES_CLIENT_ID` also sets the default of `JWT_ROLES_CLAIM_PATH`
(`resource_access.<client>.roles`), so the gateway reads the same roles the sync manages.

## Logs

| Log line | Meaning |
| --- | --- |
| `Created Keycloak role cce-gateway:<name>` | A new permission got its role |
| `Updated the description of Keycloak role cce-gateway:<name>` | A permission's methods or paths changed |
| `Deleted Keycloak role cce-gateway:<name>: it is not a permission in api_permissions` | A role without a permission was deleted |
| `Keycloak roles of cce-gateway checked against <n> permissions: <x> created, <y> updated, <z> deleted` | One sync finished |
| `Could not update the Keycloak roles of cce-gateway; trying again on the next refresh` | Keycloak could not be reached, refused the login, or `cce-gateway` is missing. The cause follows in the log. |
| `The Keycloak role sync is on, but KEYCLOAK_ROLE_SYNC_CLIENT_SECRET is empty` | At startup: the sync stays off |

## Check that it works

1. Add a row to `api_permissions`.
2. Wait for the refresh (up to `PERMISSIONS_REFRESH_INTERVAL`).
3. Look for `Created Keycloak role cce-gateway:<name>` in the gateway's log, or open realm `cce` →
   Clients → cce-gateway → Roles.
</content>
</invoke>
