Frontend integration adds `GET /api/v1/auth/capabilities`. It returns only the current authenticated account's effective permission/scope grants and an `asOf` timestamp, with `Cache-Control: no-store`. Disabled roles and expired, future or revoked assignments are excluded. `validUntil` is the earliest role/scope expiry. Account activation, password-change and authorization-version checks remain mandatory. This endpoint supplies navigation hints; it does not authorize any resource or bypass group scope, organization authority or actor independence. No schema migration or authentication-stack change is involved.

V19 implements assisted password recovery; the older reset-pending note below is superseded only for the explicit operator handoff mechanism. Verified contact delivery, MFA and emergency recovery remain pending. See [ACCOUNT_RECOVERY.md](ACCOUNT_RECOVERY.md).

# Account, session and administration foundation

Implemented on Java 17 / Spring Boot 4.1.2 / Spring Security 7. Tested with JUnit 6 and PostgreSQL 17.12. This is a backend increment, not a production deployment or completed SHG application. No real administrator account was created by this task.

Geography/group/member APIs are now implemented separately; see [GROUPS_AND_MEMBERS.md](GROUPS_AND_MEMBERS.md). Its new permissions are not automatically granted to existing accounts. Bank/payment/report and member-login functionality remains closed. References below to deferred group/geography writes describe the earlier authentication increment; use the new document for their current contracts.

## One-time administrator bootstrap

Bootstrap is a local, non-web command. It is disabled by default, serialized through a database lock, and refuses to run after **any account exists**. No bootstrap HTTP endpoint, default password or public registration exists.

1. Configure `SHG_DB_URL`, `SHG_DB_USERNAME`, and `SHG_DB_PASSWORD` outside source control. For development the account needs migration rights; production migrations must use a separate identity.
2. Create a short-lived UTF-8 password file in a protected location outside the repository, readable only by the operator/service identity. Do not place the password in command-line arguments, commit it, or paste it into chat. A UTF-8 BOM and one terminal newline are treated as file formatting.
3. Select JDK 17 and build with `mvnw.cmd clean verify`.
4. Set the bootstrap login/file path, then run:

```powershell
$env:SHG_BOOTSTRAP_LOGIN = 'initial-admin'
$env:SHG_BOOTSTRAP_PASSWORD_FILE = 'C:\secure\shg-bootstrap-password.txt'
java -jar target/shg-backend-0.0.1-SNAPSHOT.jar --spring.main.web-application-type=none --shg.bootstrap.enabled=true
```

The command migrates the configured database, creates the first account and a dated organization-scoped ADMIN assignment, appends its audit event, and closes the application context. The initial password is temporary: the account can authenticate, read its own identity and change password, but cannot administer the system until that change succeeds.

The default bootstrap role receives **USER_MANAGE, ROLE_MANAGE, GROUP_ASSIGN only**. It does not automatically receive every business or financial capability. An operator can explicitly select additional supported permissions during this one-time initialization:

```text
--shg.bootstrap.additional-permissions=GROUP_VIEW,GROUP_CREATE,GROUP_UPDATE,MEMBER_VIEW,MEMBER_CREATE,MEMBER_UPDATE
```

Review the intended initial permission/delegation ceiling before bootstrap. Do not enable financial approval permissions before the finance authority policy is agreed. HTTP administrators can delegate only permissions they currently hold at organization scope; they cannot remotely expand their own ceiling or modify their own roles. Expanding a ceiling that no administrator holds requires a separately reviewed, audited operator recovery/change procedure; no backdoor endpoint is supplied.

Remove the short-lived credential file and bootstrap environment variables after a successful command. Start the normal web application without the bootstrap flag. Serve it through HTTPS; session cookies remain Secure and HttpOnly. No insecure-cookie development profile was added.

## Browser session sequence

1. `GET /api/v1/auth/csrf` obtains a session cookie and JSON `{headerName, token}`. Keep the token in browser memory. Response is no-store.
2. `POST /api/v1/auth/login` sends JSON `{login, password}` and that CSRF header with the same session cookie. Login is CSRF-protected and rate-limited.
3. Successful login rotates the session ID, invalidates the previous CSRF token, explicitly persists the Spring Security context and returns `{id, login, passwordChangeRequired}`. Password hashes and role/permission caches are never stored in the session principal or returned by the API.
4. Fetch a new token through `GET /auth/csrf` after login. Send it on every unsafe request. The header is `X-CSRF-TOKEN`; this is not an XSRF-cookie-token contract.
5. If `passwordChangeRequired` is true, call `POST /auth/password-changes` with `{currentPassword,newPassword}`. Success is 204 and invalidates the session. Log in with the new password and obtain a new CSRF token.
6. `GET /auth/me` returns the current safe identity. `POST /auth/logout` requires CSRF, invalidates the session, clears the session cookie and returns 204. Fetch CSRF again before a later login.

Routes above are relative to `/api/v1`; no JWT, bearer tokens, remember-me cookies or frontend code are introduced. Spring Security handles session fixation and CSRF token invalidation. The JSON login controller explicitly saves its security context as required by Spring Security 7.

Every authenticated application request rechecks account activation and authorization version. Deactivation, password changes, assignment/revocation and role changes invalidate affected sessions on their next request. The idle timeout is 30 minutes; the absolute lifetime defaults to eight hours using `shg.security.absolute-session-timeout=PT8H`. Activity does not extend the absolute deadline. Scheduled role/scope expiry is also checked in authorization queries, independent of session validity.

Passwords use `{bcrypt}` encoding with cost 12, no plaintext fallback, and at least 12 Unicode code points with at most 72 UTF-8 bytes. Oversized passwords are rejected rather than truncated. Login identifiers initially use 3–150 ASCII letters/digits and `._@+-`, start with a letter/digit, and are normalized using Locale.ROOT lowercase. This is an account-identifier convention, not a member-person identity rule. Password change rejects reuse of the current password.

## Administration policy

Administration currently requires explicit **organization-scoped** authority. Group/geography-scoped role managers do not automatically gain organization administration. Permissions and scope must come from the same effective, enabled user-role grant. Role names alone have no authority.

- USER_MANAGE permits listing, creating and activating/deactivating accounts, subject to the delegation ceiling.
- ROLE_MANAGE permits role/permission configuration. Assignment and revocation additionally require GROUP_ASSIGN.
- Operators cannot assign roles to themselves, revoke their own grants, edit roles assigned to themselves, or activate/deactivate themselves.
- A role's configured permissions and a managed account's unrevoked role permissions must remain within the operator's organization-level permission ceiling. This prevents a limited user manager from taking over higher-privilege administrator accounts.
- The last active, credential-ready organization-scoped ROLE_MANAGE administrator must remain. Changes violating that invariant roll back.
- Privileged mutations hold one shared PostgreSQL policy lock and revalidate actor status/version/permissions inside the transaction. Required audit writes commit with the mutation; an audit failure rolls the mutation back.
- SHG_LEADER grants are group-only. Seeded CO/Assistant/CRP grants cannot be organization-wide. SHG_MEMBER assignments remain disabled while member login is deferred. Custom roles can receive deliberately selected scopes within the administrator's ceiling.
- Role/scope grants are effective-dated. Optional `validFrom` defaults to server time; explicit starts cannot be backdated. Ends are exclusive and must follow the start. Revocation preserves the original role/scope rows and records `revoked_at`.

### Implemented administration routes

| Method / route | Body / result |
|---|---|
| GET /users | Paged `{items,page,size,totalElements}` with safe account DTOs |
| GET /users/{id} | Safe account detail; never the entity or password hash |
| POST /users | `{login,temporaryPassword,reason}` → 201; no role assigned automatically |
| POST /users/{id}/activation | `{expectedVersion,reason}` → updated safe DTO |
| POST /users/{id}/deactivation | `{expectedVersion,reason}` → updated safe DTO |
| GET /roles | Paged role definitions and permission codes |
| GET /roles/{id} | Role definition and current version/permissions |
| POST /roles | `{code,name,reason}` → 201; starts with no permissions |
| PATCH /roles/{id} | `{name,enabled,expectedVersion,reason}` |
| PUT /roles/{id}/permissions | `{permissions:[codes],expectedVersion,reason}`; replace configured set |
| GET /permissions | Fixed server-supported BRD catalogue |
| GET /users/{id}/role-assignments | Paged retained history with scope kind, target, descendants and validity |
| POST /users/{id}/role-assignments | `{roleId,scopeKind,scopeId?,includeDescendants?,validFrom?,validTo?,reason}` → 201 |
| POST /users/{id}/role-assignments/{assignmentId}/revocation | `{reason}` → 204 |

`scopeKind` is ORGANIZATION, GROUP or GEOGRAPHY. Organization scope has no scopeId. Group/geography scope requires a real FK-backed ID; descendant expansion applies to geography only. Their write APIs are described in [GROUPS_AND_MEMBERS.md](GROUPS_AND_MEMBERS.md). The assignment command creates a role grant and its scope atomically; the separately proposed `/scope-assignments` endpoint is not implemented. A reason is mandatory for administration writes. List endpoints default to 20 rows, maximum 100, with stable ordering. Role codes use uppercase ASCII letters/digits/underscores. Password-bearing request DTOs redact their `toString()` values; entities are not HTTP responses.

Missing/expired authentication returns a JSON 401, denied authority/CSRF a JSON 403, invalid data 400, stale versions/duplicates/invariant conflicts 409 and throttled login 429. Error bodies do not contain raw exception messages, password fields or SQL. Unexpected application errors have a correlation ID and log only exception type plus that ID. Logs must remain access-controlled.

## Throttling and audit

The five-minute database-backed login window defaults to 10 attempts per normalized account and 100 per source address. Configure `shg.security.login-account-limit` / `shg.security.login-address-limit` for the deployment's NAT/proxy/workload. All attempts consume capacity, including successful ones. Keys are hashed and old buckets are cleaned after a day. Password-change checks also consume throttling capacity. Do not trust arbitrary forwarded IP headers; trusted proxy configuration and perimeter rate limits remain deployment work.

Successful login, logout, bootstrap, account changes, password changes, role edits and assignments/revocations produce audit records. Privileged changes retain safe before/after fields, effective actor role/permission snapshots and references to dated scope grants. Passwords/hashes and tokens are excluded. Logout audit is best effort so an audit-insert failure does not restore a logged-out session; it produces an operational error. Other required audit failures abort their business transaction. Failed login attempts persist in throttling counters; richer authentication telemetry and alerting remain production hardening work.

## Verification and remaining gates

Tests cover password byte limits, CSRF on login, session rotation, stale CSRF rejection, temporary-password restrictions, password-change revocation, deactivation, role grant/revocation, expiry, escalation/self-change denial, last-admin protection, audit-failure rollback, safe audit snapshots, bootstrap command execution and V1→V2 migration preservation. See [VALIDATION.md](VALIDATION.md) for the latest test count and executed environment.

Password reset/delivery, MFA, persistent/distributed sessions, localized Tamil error text, detailed security alerts, production TLS/proxy setup, database runtime grants, recovery runbooks and privilege dual control remain explicit production gates. Current policy defaults are implementation choices to validate with the client. No claim of production readiness or completed financial controls is made. Unimplemented group/member/loan/payment/report routes remain denied. The original BRD is unchanged.
