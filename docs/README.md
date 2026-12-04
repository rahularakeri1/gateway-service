# Gateway service documentation

The gateway is the front door to the CCE services. It routes each request to the right service,
checks the caller's Keycloak login, and checks that the caller's role allows the request.

| Document | Read it to |
| --- | --- |
| [Overview](overview.md) | Understand what the gateway does, step by step, and how the code is laid out |
| [Authentication](authentication.md) | Understand the token checks, Basic login, and the 401 answers |
| [Permissions](permissions.md) | Add, change or remove a permission; understand 403 answers |
| [Keycloak role sync](keycloak-role-sync.md) | Keep the Keycloak roles the same as the permissions |
| [Configuration](configuration.md) | Look up every setting and its default |
| [Operations](operations.md) | Run, monitor and troubleshoot the gateway |
| [Development](development.md) | Build, test and change the code |

## Quick facts

- Port: `8090`
- Keycloak realm: `cce`; the gateway's client: `cce-gateway`
- Permissions: PostgreSQL table `api_permissions`, read every 5 minutes
- Needs at startup: a database connection. Keycloak and the services behind it may come later.
</content>
</invoke>
