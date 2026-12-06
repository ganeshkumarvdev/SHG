V19 assisted recovery requires current-password reauthentication, organization USER_MANAGE/PASSWORD_RESET_ISSUE, self-reset denial and the existing delegation ceiling. Redemption rechecks issuer and target state, uses short-lived one-time random tokens stored only as hashes, rotates account authorization version and never automatically logs in. See [recovery contract](../../backend/ACCOUNT_RECOVERY.md).

V18 closure reads require scoped LOAN_CLOSURE_VIEW plus loan/payment/reconciliation views. Request and verification add explicit capabilities; final decisions require organization LOAN_CLOSURE_APPROVE. Requester, verifier and final Admin must differ. Proof is private, scanner-cleared and hash-pinned; no user-supplied CLEAN verdict is accepted. See [closure contract](../../backend/LOAN_CLOSURE.md).

V17 report queries intersect REPORT_VIEW, GROUP_VIEW, LOAN_VIEW and REPAYMENT_VIEW for each group before aggregation, pagination and counts. Export adds REPORT_EXPORT at the same scope and mandatory audit before returning bytes. CSV formula prefixes are neutralized; contacts, bank references and receipt files are excluded. See [report contract](../../backend/OPERATIONAL_REPORTS.md).

V16 background delivery uses retained, explicit manager delegations and fresh account/version/organization/group/recipient checks under the authorization policy lock. It creates no thread-local user login. Disabled/superseded or stale-policy delegations do not deliver. Payment notices reuse independent review rules. See [scheduled reminder contract](../../backend/SCHEDULED_REMINDERS.md).

V15 personal notification access requires current recipient ownership plus effective LOAN_VIEW and REPAYMENT_VIEW for the loan group. Configuring/running reminders additionally requires organization REMINDER_SEND. The HTTP security allowlist exposes only authenticated inbox/summary GET and read-acknowledgement POST routes; service checks enforce scope on every request. No role-name bypass or automatic grant is introduced. See [notification contract](../../backend/NOTIFICATIONS.md).

# Security design

V13 reconciliation requires scoped RECONCILIATION_VIEW/LOAN_VIEW/REPAYMENT_VIEW and organization RECONCILIATION_MANAGE for commands. The canonical importer cannot self-match; exact event/loan/kind/amount constraints and locked active-match checks prevent reuse. UTF-8 CSV is bounded/strictly parsed and retained privately as immutable bytes/hash; no spreadsheet evaluator, remote-file fetch, raw-source download or financial adjustment is introduced. Bank reference text is data, not executable content; future exports need formula protections. Retries reauthorize, audit omits raw references/content, and read views receive SELECT only. [V13 contract](../../backend/BANK_RECONCILIATION.md).

V12 reversal controls: both organization-level approval/reversal capabilities plus source-scoped view, different requester/decider, owner-only pending supporting uploads/scans, mandatory selected CLEAN hash-pinned files for positive compensation and explicit bank confirmation. Reversal documents use the established private validation/storage/scanner contract. Scanner transport runs outside transactions and reauthorizes/hash-checks before recording results; no public scan-verdict endpoint exists. Downloads require scoped view, successful scan/hash and attachment/no-store/nosniff. Original/compensating financial rows and supporting metadata/pins are immutable; deferred checks bind exact balanced compensation to approval. [V12 contract and boundaries](../../backend/PAYMENT_REVERSALS.md).

V7 review controls now enforce author submission with selected current-revision clean/hash-verified proof, scoped review visibility/permissions, a different user for every review decision, explicit rejection authority, immutable request/proof/decision history and expected-version races. Self-review and proof/state consistency also have database backstops. Scope is rechecked before cached replay; no role name bypass exists. Positive verification revalidates context/blobs; negative returns can resolve changed/unavailable evidence without marking it verified. No approval/ledger is implemented. [Exact current behavior](../../backend/PAYMENT_REVIEW.md).

Repayment proof update (2026-11-21): bounded private PNG/JPEG/PDF uploads now use generated paths, type/signature checks, bounded image decoding, immutable revision-bound hashes and quarantine by default. Scoped CLEAN downloads force attachment/no-store/nosniff and recheck actual bytes/hash. Unknown scanner responses never grant clearance; network scanning holds no financial/policy locks and reauthorizes after completion. Uncommitted writes are cleaned after rollback. Human verification, content-disarm/real-engine acceptance, rescanning/retention, quotas and production restore remain separate gates. [Exact implementation](../../backend/REPAYMENT_INTAKE.md).

Financial capture update (2026-11-19): bank/loan APIs retain session/CSRF/revocation controls. SQL scopes filter counts/paging/details. Separate scoped account-reference permission controls full values; audit/replay payloads omit raw references. DTOs cannot set actor, lifecycle, balance or parent group/loan identity. Snapshot/audit/idempotency commit atomically; immutable triggers and same-loan foreign keys provide database backstops. Source-reference text is not verified evidence. Production grants/encryption, uploads and approval/ledger controls remain release work.

[Current bank/loan contracts](../../backend/BANKS_AND_LOANS.md); [validation evidence](../../backend/VALIDATION.md).

Status: proposed security architecture. Sources: BRD §§4–6,17,19 and current task. Exact operational policy values require approval before launch; controls are enforced on the server.

Implementation update (2026-11-19): local one-time bootstrap, bcrypt credentials, JSON session login/logout, CSRF bootstrap/refresh, temporary-password changes, idle/absolute expiry, account/version revocation, database throttling, safe JSON errors and guarded user/role administration are implemented. The reset/MFA/distributed-session/deployment controls below remain planned. Current code-level defaults and operational instructions are in [AUTHENTICATION.md](../../backend/AUTHENTICATION.md); they do not establish production readiness or final client policy approval.

Container verification update (2026-11-21): local Nginx HTTPS preserves Secure/HttpOnly host-prefixed sessions and CSRF refresh/rotation. Its exact private IP alone is trusted by the container profile; caller-supplied forwarding headers are replaced. No backend/DB/management port is published, and management binds container loopback with only GET minimal health exceptions on port 9090. The runtime database login has application DML only and no schema CREATE, superuser, TRUNCATE or migration-history access. The separate migrator owns schema changes. Secret mounts are service-specific and excluded from the build context. These local controls do not settle production DB TLS, secret rotation, monitoring or release policy. [Exact operational configuration](../../ops/README.md).

## Browser authentication options

| Option | Benefits | Costs / threats | Decision |
|---|---|---|---|
| Server session with opaque cookie | Immediate revocation, no browser token storage, simple same-origin deployment | CSRF protection required; server state; restart logout if process-local | Recommended for Angular 20 through Nginx |
| JWT bearer access token | Useful for separately operated APIs/mobile clients and distributed validation | Theft/XSS exposure, stale role grants, refresh rotation and revocation complexity | Not selected initially; reconsider with concrete external-client needs |

Use HTTPS same-origin `/api`; browser session cookie is Secure, HttpOnly, host-only, Path=/, SameSite=Lax proposed. No session IDs in URLs or localStorage. Use a host-prefixed cookie name when supported by the deployed configuration. CORS disabled for same-origin production; exact development origins only when needed, credentials enabled only for those origins, never wildcard credentials. Trust forwarded headers only from the Nginx network.

Spring Security's CSRF protection remains enabled for unsafe requests, including login/logout. Proposed SPA flow: GET `/api/v1/auth/csrf` materializes a session CSRF token and returns a token/header-name DTO with Cache-Control: no-store; Angular sends it as `X-CSRF-TOKEN` on unsafe requests. Use Spring's SPA-aware token handling and fetch a fresh token after login/logout and session expiry. Do not combine this header approach accidentally with a different Angular XSRF cookie contract. Origin checks and SameSite are supplementary; they do not replace tokens. [Spring Security CSRF guidance](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html) documents default protection and SPA integration requirements.

Rotate session identity on login, invalidate on logout/password reset/deactivation, and expire idle and absolute lifetimes. Proposed values for client review: 30 minutes idle, 8 hours absolute, no remember-me. Do not silently extend absolute expiry. Reauthenticate for role elevation, sensitive reset and reversal approval after an agreed interval. Session concurrency limits and mandatory MFA for privileged accounts require an explicit operational decision. No claim of MFA implementation is made.

Initially one process may retain sessions in memory; deployment/restart logs users out. If persistent sessions are required, select Spring Session JDBC on PostgreSQL as a reviewed extension with Flyway-managed schema. Multiple instances require a shared session store and reliable authorization invalidation before scaling.

## Credentials and account lifecycle

Use Spring PasswordEncoder with an adaptive salted hash and algorithm identifier for future upgrades. Proposed default is bcrypt via DelegatingPasswordEncoder; benchmark cost on the VPS and reject inputs exceeding bcrypt's supported byte length rather than truncating. Confirm Tamil/Unicode password handling. Allow long passphrases within a documented byte cap, do not log credentials, and rehash on successful login when parameters change. Argon2id is an alternative if its dependency and memory cost are deliberately accepted; no extra library installed here. [Spring password storage documentation](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html) supports adaptive one-way hashing and parameter tuning.

Admin-provisioned accounts initially, no public self-registration. Bootstrap the first administrator through a one-time operational procedure and force credential setup; no source-controlled credentials. Deactivate accounts without removing history. Password change/reset invalidates existing sessions and outstanding reset tokens, and increments credential/authorization version.

Reset: generic accepted response avoids account enumeration; use cryptographically random, short-lived, single-use tokens, store only hashes, bind to user/purpose/expiry, consume atomically and rate-limit. Do not log reset URLs. Proposed expiry is 15 minutes, subject to delivery-channel decision. BRD does not establish email/SMS availability: secure reset delivery and identity verification are a release gate; do not expose raw reset tokens to an ordinary admin/browser. If unavailable, implement an approved supervised identity-verification/setup process with audit before enabling reset.

Rate-limit login/reset by account and network with bounded delays and generic errors; avoid permanent lockouts that enable denial of service. Record attempts without passwords/tokens. Agree thresholds after load and abuse testing. All authenticated requests check active account and current authorization version, with transaction-time policy rechecks for financial actions.

## Authorization and data exposure

Follow [RBAC design](RBAC_DESIGN.md): permission and role-bound explicit scope, immutable submitter self-approval guard, backend query predicates and bounded system jobs. A group ID, UUID or hidden UI button is not an authorization control. Restrict member contact/DOB and bank account references by field-level DTOs. Report export requires REPORT_EXPORT in addition to view and scope. Sanitize CSV cells that could be interpreted as spreadsheet formulas. Personal pages and evidence responses use private/no-store caching; never cache scoped results globally.

## File upload lifecycle

Authorize upload intent against a specific permitted payment/closure revision. Accept only reviewed media types (proposed PDF, JPEG, PNG) with agreed count/size caps enforced by Nginx and application streaming limits. Validate extension, detected content, parser behavior and file signature; do not trust Content-Type or filename. Reject executable/HTML/SVG/archive types initially. Randomize storage key, normalize display name, block path traversal, and retain a content hash. Quarantine before validation/scanning; only CLEAN attachments can be used for verification/approval. If scanner/validation fails, evidence remains unavailable and workflow is blocked.

Store outside webroot on a private persistent volume initially. Authorization is checked for upload, link, read and download; attachment IDs do not grant access. Serve as download with Content-Disposition attachment and nosniff, avoid inline active PDF previews, and do not execute conversion tools unsandboxed. Approval pins the exact evidence hash/revision. No user deletion/replacement of posted evidence. Clean up abandoned quarantined uploads under a defined retention policy; never garbage-collect linked historical evidence. Object storage can replace the storage adapter later without public buckets.

## Threats and controls

| Threat | Required control / evidence |
|---|---|
| Cross-group IDOR, export leaks | Scope predicates for lists/detail/aggregate/evidence; adversarial tests |
| Privilege escalation | Guarded delegation ceilings, explicit global scope, audited grant changes |
| Replayed/double-approved payment | Idempotency, unique posting keys, loan locks, current revision verification |
| SQL injection / mass assignment | Parameterized queries, allowlisted sorting, dedicated writable DTOs |
| XSS/session theft/CSRF | HttpOnly session, CSRF, output escaping, CSP coordinated with Angular, no browser bearer storage |
| Evidence malware / resource exhaustion | Type/size limits, quarantine, scanning, private retrieval |
| Unauthorized ledger tampering | Restricted DB role, immutable postings/allocations/audit, monitored administration |
| Secret or PII leakage | Redacted logs, no body logging for sensitive endpoints, restricted backups and exports |
| VPS compromise / data loss | Patching, least privilege, encrypted off-host backups, tested restore and key recovery |

Use centralized exception handling with safe messages and correlation IDs. Security headers include HSTS after HTTPS readiness, nosniff, restrictive framing and referrer policy; CSP must be tested against actual Angular assets. Restrict Actuator/health detail, Swagger and API docs to authorized operators or disable public access in production. Swagger interactive requests must honor session/CSRF policy.

## Audit, secrets and privacy

Financial audit is committed with the financial transaction; failure to append required audit aborts the operation. Security-denied attempts use separate bounded operational logging because no business transaction commits. Record actor, role/scope snapshot, affected resource, safe changes, reason, decision/posting references and UTC time. Never include passwords, session/reset tokens, raw evidence or complete bank references in logs. Append-only runtime access is not protection against a database owner; privileged maintenance needs separate credentials, access logs and off-host audit export/backup.

Secrets come from protected deployment configuration/secret files, never repository or image layers. Separate migration and runtime identities. Encrypt off-host backups and transport; assess provider disk encryption and key custody. Client/legal owner must specify privacy notices, consent/other processing basis, retention, subject access and incident handling for personal and financial data. This design makes no unsupported legal-compliance assertion.
