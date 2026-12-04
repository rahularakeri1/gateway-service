# Authentication

A route with the `JwtValidationFilter` needs a login. The caller sends one of:

- **a Bearer token**: `Authorization: Bearer <token>`, a Keycloak access token;
- **Basic credentials**: `Authorization: Basic <base64(user:password)>`, only if Basic login is
  turned on. The gateway swaps them for a token and then checks that token the same way.

Routes without the `JwtValidationFilter` need no login.

## Token checks

The gateway accepts a token only if all of these are true:

| Check | Must be | Setting |
| --- | --- | --- |
| Signature | Signed by one of the realm's keys, with RS256, RS384, RS512, ES256, ES384 or ES512 | — |
| Issuer (`iss`) | Exactly the configured issuer | `JWT_ISSUER` |
| Audience (`aud`) | Contains the configured audience | `JWT_AUDIENCE` (default `cce-gateway`) |
| Expiry (`exp`, `nbf`) | Valid now. No extra time is allowed. | — |

If a check fails, the answer is **401 Unauthorized**.

**The realm's keys** come from `<JWT_ISSUER>/protocol/openid-connect/certs`. The gateway keeps them
for 5 minutes and fetches them again in the background shortly before that. When a token has a key
id it does not know (Keycloak rotated its keys), it fetches them at once.

**The issuer must be the address the caller used to get the token.** Keycloak writes the address it
was called on into `iss`. Example: callers get tokens from `https://cce.example.org/auth`, so
`JWT_ISSUER=https://cce.example.org/auth/realms/cce`. The gateway must also be able to reach that
address to fetch the keys. Inside a cluster, a host alias can point that name at the ingress.

### The audience

Keycloak puts a client's name into `aud` only when the token was asked for with an audience mapper.
In the `cce` realm, the client scope `gateway-audience` does this: it adds `aud=cce-gateway`. Every
client whose tokens call the gateway (for example `cce-insights-ui`, `openhim-emitter-adaptor`)
needs that scope.

## Where the roles are read

After the checks, the gateway reads the caller's roles from the claim at `JWT_ROLES_CLAIM_PATH`.
The default is `resource_access.cce-gateway.roles`: the caller's **client roles** of `cce-gateway`.

```json
{
  "resource_access": {
    "cce-gateway": { "roles": ["INSIGHTS_READ", "COMPLIANCE_READ"] }
  }
}
```

The path is split at dots. The first part is the claim; the rest walk into it. The last part must be
a list. If the path finds nothing, the caller has no roles, and requests that need a permission get
403. See [Permissions](permissions.md) for how roles are matched.

## What the service behind the route receives

When a request is allowed, the gateway adds two headers before it forwards the request:

| Header | Value |
| --- | --- |
| `X-User-Name` | The caller: `preferred_username`, or else `sub`, or else `email`, or else `unknown` |
| `X-Auth-Token` | The access token. With Basic login, this is the token the gateway got from Keycloak. |

The original `Authorization` header is forwarded too.

## Basic login

Some systems can only send Basic credentials (for example OpenHIM channels). For them, the gateway
can swap the credentials for a token.

1. The caller sends `Authorization: Basic <base64(user:password)>`.
2. The gateway asks Keycloak for a token with the password grant: the user's name and password,
   plus its own client and secret (`BASIC_AUTH_CLIENT_ID`, `BASIC_AUTH_CLIENT_SECRET`).
3. It checks that token as above, and checks the permissions.

The gateway **keeps each token** until 30 seconds before it expires, so it does not ask Keycloak on
every request. The cache is keyed by a SHA-256 hash of the credentials; the password itself is not
kept.

If Basic login is off, a Basic header gets 401 `Basic authentication is not enabled`.

### Keycloak setup for Basic login

Use a **separate** client, not `cce-gateway`:

- Client ID: for example `openhim-basic`
- Client authentication: on (it has a secret)
- Direct access grants: on (the password grant needs it)
- Standard flow and service accounts: off

Then create the user the other system logs in as, and give it the `cce-gateway` role it needs (for
example `EMITTER_INBOUND_WRITE`). In deploy-scripts, `keycloak-inbound-basic.sh` does this.

| Setting | Default | Meaning |
| --- | --- | --- |
| `BASIC_AUTH_ENABLED` | `false` | Accept Basic credentials |
| `BASIC_AUTH_TOKEN_URI` | `http://localhost:8080/auth/realms/cce/protocol/openid-connect/token` | Keycloak's token address. Must be the realm of `JWT_ISSUER`. |
| `BASIC_AUTH_CLIENT_ID` | `openhim-basic` | The client for the password grant |
| `BASIC_AUTH_CLIENT_SECRET` | empty | That client's secret. Keep it in a secret store. |

The password grant is old (OAuth 2.1 drops it). It is here only for systems that cannot send a
token.

## Paths that skip the login

On a route with the `JwtValidationFilter`, these paths are let through without a login:

- paths that start with `/actuator`, `/health`, `/info` or `/public`
- the path `/` exactly

Do not route a service's own `/actuator` through the gateway: it would be open.

## Answers

| Status | Body `message` | Cause |
| --- | --- | --- |
| 401 | `Missing or invalid Authorization header` | No `Authorization` header, or not `Bearer` or `Basic` |
| 401 | `Invalid or expired token` | A token check failed. The gateway's log says which. |
| 401 | `Basic authentication is not enabled` | Basic header, but `BASIC_AUTH_ENABLED=false` |
| 401 | `Failed to exchange Basic credentials for a token: ...` | Keycloak refused the user or the client |
| 403 | `Access denied: Insufficient permissions` | Valid token, but no role allows this method and path |
| 5xx | `Internal server error`, or the standard text such as `Gateway Timeout` | The login and permission were fine, but the service behind the route failed or cannot be reached. This is the same for a Bearer token and for Basic login. The answer has an `errorId`; see [Operations → 5xx answers](operations.md#5xx-answers). |

Example body:

```json
{"error":"Unauthorized","message":"Invalid or expired token","status":401}
```
</content>
</invoke>
