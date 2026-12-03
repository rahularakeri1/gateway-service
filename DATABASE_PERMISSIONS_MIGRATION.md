# Database-Backed Permissions Migration Guide

This document describes the migration from YAML-based permissions to database-backed permissions in the Gateway Service.

## 🎯 Overview

The gateway service now loads permission configurations from a PostgreSQL database instead of `application.yml`. This enables:
- ✅ **Dynamic permission management** - Update permissions without restarting the service (each replica re-reads the table every 15 seconds)
- ✅ **Centralized configuration** - Single source of truth in the database
- ✅ **Easier maintenance** - Add/modify permissions via SQL or API
- ✅ **Audit trail** - Track permission changes with timestamps
- ✅ **Scalability** - Share permissions across multiple gateway instances

---


### Components Added

1. **`ApiPermission.java`** - Entity representing database table
2. **`ApiPermissionRepository.java`** - R2DBC reactive repository
3. **`DatabasePermissionLoader.java`** - Service to load permissions on startup
4. **Database configuration** - R2DBC connection settings

---

## 📦 Database Schema

### Table: `api_permissions`

```sql
CREATE TABLE api_permissions (
	id BIGSERIAL PRIMARY KEY,
	permission_name VARCHAR(100) NOT NULL,
	http_method VARCHAR(10) NOT NULL,
	uri_pattern VARCHAR(255) NOT NULL,
	description TEXT,
	resource_category VARCHAR(50),
	created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
	updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
	CONSTRAINT unique_permission_method_uri UNIQUE (permission_name, http_method, uri_pattern)
);
```

### Indexes
- `idx_permission_name` - Fast lookups by permission name
- `idx_resource_category` - Group by resource category

### Trigger
- Automatically updates `updated_at` timestamp on row modification

---

## 🚀 Setup Instructions

### Step 1: Database Configuration

The database connection is configured in `application.yml`:

```yaml
spring:
r2dbc:
	url: ${DATABASE_URL:r2dbc:postgresql://localhost:5432/admin_service}
	username: ${DATABASE_USERNAME:opensrp}
	password: ${DATABASE_PASSWORD:opensrp123}
```

**Environment Variables:**
```bash
DATABASE_URL=r2dbc:postgresql://localhost:5432/admin_service
DATABASE_USERNAME=opensrp
DATABASE_PASSWORD=opensrp123
```

### Step 2: Run Database Migration

Execute the SQL migration script to create the table and populate initial data:

```bash
# Using psql
psql -U opensrp -d admin_service -f src/main/resources/db/migration/V1__create_api_permissions_table.sql

# Or using connection string
psql "postgresql://opensrp:opensrp123@localhost:5432/admin_service" -f src/main/resources/db/migration/V1__create_api_permissions_table.sql
```

### Step 3: Verify Data

```sql
-- Check total permissions
SELECT COUNT(*) FROM api_permissions;

-- View permissions by category
SELECT resource_category, COUNT(*)
FROM api_permissions
GROUP BY resource_category
ORDER BY resource_category;

-- View all USER permissions
SELECT permission_name, http_method, uri_pattern, description
FROM api_permissions
WHERE permission_name LIKE 'USER_%'
ORDER BY permission_name, http_method;
```

### Step 4: Start the Gateway Service

```bash
# Build the project
./gradlew build

# Run the service
./gradlew bootRun

# Or with environment variables
DATABASE_URL=r2dbc:postgresql://localhost:5432/admin_service \
DATABASE_USERNAME=opensrp \
DATABASE_PASSWORD=opensrp123 \
./gradlew bootRun
```

---

## 🔄 How It Works

### Startup Flow

1. **Application starts** → `GatewayServiceApplication.main()`
2. **Spring Boot initializes** → R2DBC connection established
3. **`ApplicationReadyEvent` fired** → `DatabasePermissionLoader.loadPermissionsFromDatabase()`
4. **Permissions loaded** → Converted to `PermissionConfig` format
5. **Authorization active** → `AuthorizationService` uses loaded permissions
6. **Refresh timer starts** → every `PERMISSIONS_REFRESH_INTERVAL_MS` (default 15 s) `PermissionRefreshScheduler` re-reads `api_permissions` and swaps the rules in only if they changed (see [Refreshing Permissions](#refreshing-permissions))

### Runtime Flow

```
Request → JwtValidationFilter
	→ Extract JWT
	→ Validate Token
	→ Extract Permissions (from JWT)
	→ AuthorizationService.isAuthorized()
	→ Check against database-loaded permissions
	→ Allow/Deny
```

---

## 📊 Data Examples

### Sample Permission Entries

```sql
-- USER_READ permission (2 rules)
INSERT INTO api_permissions (permission_name, http_method, uri_pattern, description, resource_category) VALUES
('USER_READ', 'GET', '/admin/users/*', 'View specific user details', 'Users'),
('USER_READ', 'GET', '/admin/users', 'List all users', 'Users');

-- USER_CREATE_UPDATE permission (3 rules)
INSERT INTO api_permissions (permission_name, http_method, uri_pattern, description, resource_category) VALUES
('USER_CREATE_UPDATE', 'POST', '/admin/users', 'Create new user', 'Users'),
('USER_CREATE_UPDATE', 'PUT', '/admin/users/*', 'Update user details', 'Users'),
('USER_CREATE_UPDATE', 'PATCH', '/admin/users/*', 'Partially update user', 'Users');
```
---

## 🔧 Adding New Permissions

### Option 1: Direct SQL Insert

```sql
INSERT INTO api_permissions (permission_name, http_method, uri_pattern, description, resource_category)
VALUES ('REPORT_READ', 'GET', '/admin/reports/*', 'View reports', 'Reports');
```

### Option 2: Bulk Insert

```sql
INSERT INTO api_permissions (permission_name, http_method, uri_pattern, description, resource_category) VALUES
('REPORT_READ', 'GET', '/admin/reports', 'List all reports', 'Reports'),
('REPORT_READ', 'GET', '/admin/reports/*', 'View specific report', 'Reports'),
('REPORT_CREATE_UPDATE', 'POST', '/admin/reports', 'Create report', 'Reports'),
('REPORT_CREATE_UPDATE', 'PUT', '/admin/reports/*', 'Update report', 'Reports'),
('REPORT_DELETE', 'DELETE', '/admin/reports/*', 'Delete report', 'Reports');
```

### After Adding Permissions

No restart is needed. Every gateway replica picks the change up on its next refresh, so it is live on all replicas within `PERMISSIONS_REFRESH_INTERVAL_MS` (default 15 seconds). The log shows it on each replica:

```
Permission refresh: rules changed, now 21 rows covering 9 permission names
```

---

## 🔁 Refreshing Permissions

`PermissionRefreshScheduler` re-reads `api_permissions` on a fixed delay. Each replica runs its own timer, so any number of replicas converge within one interval and nothing is pushed between pods. Requests never query the database: they keep reading the in-memory rules, which the timer swaps (the field is `volatile`).

| Setting | Env var | Default |
|---|---|---|
| `permissions.refresh.enabled` | `PERMISSIONS_REFRESH_ENABLED` | `true` (set `false` to load once at startup only) |
| `permissions.refresh.interval-ms` | `PERMISSIONS_REFRESH_INTERVAL_MS` | `15000` (minimum `1000`; a smaller value stops the service from starting) |

Behavior to know:

- **Unchanged table** → nothing is swapped and nothing is logged above DEBUG (the comparison ignores row order).
- **Database error or timeout (10 s)** → the current rules stay in force, a one-line WARN is logged and the next tick tries again. A gateway that started while the database was down (YAML fallback rules) therefore corrects itself once the database is back.
- **Empty table** → the current rules stay in force and a WARN is logged. Deleting *every* row therefore does not revoke the rules in memory; remove rows individually, or restart the gateway, if that is really intended.
- **Deleted rows** apply like any other change: the rule disappears from every replica within one interval.
- `POST /api/permissions/sync-to-keycloak` still reloads the rules too, but it also pushes roles to Keycloak and deletes Keycloak roles that have no rows. It is not needed for permission changes any more.
