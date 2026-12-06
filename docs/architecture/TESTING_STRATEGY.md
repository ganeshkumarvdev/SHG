V19 recovery coverage includes hash-only persistence/redaction, short validity, one-time/concurrent redemption, supersession/revocation, target/issuer authority changes, session revocation, CSRF, password policy, persistent rate counters and audit rollback. See [validation evidence](../../backend/VALIDATION.md).

V18 coverage adds positive bank-matched three-person closure, proof quarantine/ownership, audit/loan-state rollback, source changes/rejection history, external-date/dues/pending-intake gates, concurrent decisions, scanner reauthorization and deferred proof/status completeness. Existing legacy closed-state guard fixtures use privileged synthetic setup only; runtime cannot disable triggers. See [validation evidence](../../backend/VALIDATION.md).

V17 coverage adds exact approved/net/reversal totals, scope-intersection attacks, unapproved balance nullability, registration/payment date semantics, geographical/staff filtering, overdue boundaries, export capability/audit rollback and CSV injection/escaping/size protections. Docker smoke checks reporting view SELECT-only grants and actual HTTPS export. See [validation evidence](../../backend/VALIDATION.md).

V16 coverage adds concurrent worker processing without a browser identity, retained disable/revision behavior, policy/delegator/recipient revocation, quiet hours, audit rollback/backoff, and independent verification/approval/correction notices. Docker smoke enables the real timer and waits for an explicitly enrolled delivery. See [validation evidence](../../backend/VALIDATION.md).

V15 reminder coverage includes quiet-hour boundaries, midnight crossing, timing validation, configured delivery, cooldown, current recipient scope, ownership, acknowledgement, stale policy rejection, audit rollback and non-posting invariants. See [validation evidence](../../backend/VALIDATION.md).

V14 coverage adds loan-scoped follow-up records, retained revisions, non-posting contact observations, current staff eligibility, expired assignments, cross-loan retry isolation, stale-version rejection, idempotent replay and audit rollback. Docker smoke exercises follow-up creation/history with unchanged financial summary. See [validation evidence](../../backend/VALIDATION.md).

# Testing strategy

Latest V13 result: **201 tests pass (38 unit/MVC + 163 PostgreSQL-backed), zero failures/errors/skips**, Java 17 `verify`. Seven CSV parser and sixteen reconciliation workflow scenarios cover input bounds/encoding/quotes/facts, exact immutable import/overlap provenance, independent scope/amount/kind matching, retained withdrawals, retry revocation, active-event races, original/reversal history, timing and rollback/database guards. Source-record API ordering is verified. V1–V13 upgrade passes. Docker HTTPS smoke passes real normalized CSV import/read projections and runtime SELECT-only view privileges while preserving existing financial/security gates; no ledger or balance certification is inferred. [Evidence and remaining acceptance limits](../../backend/VALIDATION.md).

V12 HTTPS Compose smoke passes after adding the missing SELECT-only runtime grant for the effective-allocation view. It explicitly rejects view DML privileges and validates net projections, missing reversal authority, existing loan/final-approval gates, TLS/session/quarantine and DB readiness. Cleanup completed. Positive compensation and supporting-document scenarios remain covered by PostgreSQL integration tests with the deterministic scanner fixture; real-engine and bank-reconciliation acceptance remain pending.

Latest V12 regression result: **178 tests pass (31 unit/MVC + 147 PostgreSQL-backed), zero failures/errors/skips**, Java 17 `verify`. Sixteen new reversal cases cover exact compensating entries/net balances, two-Admin authority, supporting evidence/private download/scanning, scope and requester-only writes, bank confirmation, rejected/tampered proof, retained requests and retry authorization, concurrent requests/decisions, net reposting, closed-loan rules, upload/financial audit rollback, scanner reauthorization and deferred database integrity. V1–V12 upgrade passes. Positive scanning uses the existing protocol fixture. Runtime view privileges are checked separately by HTTPS Compose smoke. [Validation evidence](../../backend/VALIDATION.md).

Latest V11 result: **162 tests pass (31 unit/MVC + 131 PostgreSQL-backed), zero failures/errors/skips**, Java 17 Maven `verify`; repayment suite has 59 cases. Twelve new scenarios exercise independent Admin final decisions, exact ledger/application/unapplied reconciliation, stale/competing allocations, proof integrity, negative correction/rejection, revoked-authority replay, scope isolation, database commit backstops, history immutability and audit rollback. Sequential V1–V11 upgrade passes. Docker HTTPS smoke passes V11 startup, unpaid financial projections and final-approval authority denial alongside existing session/receipt controls; positive posting uses a scanner protocol fixture in integration tests. [Evidence and remaining acceptance boundaries](../../backend/VALIDATION.md).

V10 Docker HTTPS smoke also passes the current migration, loan approval, restricted-runtime, session/CSRF, receipt-quarantine and readiness checks. Disposable cleanup completed. Positive allocation/receipt paths use the integration-test scanner protocol fixture; real-engine and financial-posting acceptance remain pending.

Latest V10 result: **150 tests pass (31 unit/MVC + 119 PostgreSQL-backed), zero failures/errors/skips**, Java 17 `clean verify`. Ten new allocation scenarios test verified/approved source eligibility, exact partial/unapplied/advance amounts, no balance/version effects, immutable revisions, current authorization, cross-group isolation, receipt recheck, audit rollback, stale writers/races and database reconciliation/frozen lines. V1–V10 upgrade passes. Positive scan-dependent preparation uses the deterministic ClamAV protocol fixture. [Evidence and limits](../../backend/VALIDATION.md), [V10 contracts](../../backend/ALLOCATION_PLANS.md).

V9 HTTPS Compose smoke also passes, including actual Admin mode selection, schedule capture, approval/activation and retained approval read-back through Nginx, followed by the existing security/quarantine checks and disposable-resource cleanup.

Latest V9 result: **140 tests pass (31 unit/MVC + 109 PostgreSQL-backed), zero failures/errors/skips** using Java 17 Maven `verify`. Nine new loan scenarios cover Admin allocation selection, multiple loans in one group, exact-source approval, effective dates, history immutability, organization versus group authority, audit rollback, automatic-rule gating, direct-SQL activation denial, approval races, revoked-authority replay and inactive lenders. V1–V9 upgrade passes. [Validation evidence](../../backend/VALIDATION.md), [implemented loan approval boundary](../../backend/LOAN_APPROVAL.md).

Latest V8 result: **131 tests pass (31 unit/MVC + 100 PostgreSQL-backed), zero failures/errors/skips** through Java 17 `clean verify`. New scenarios verify scoped management of another author's draft, retained amount/editor provenance, idempotent correction, rejection of edits after submission, contributor review prevention in service and PostgreSQL, independent verification and prevention of permission borrowing across groups. Sequential V1–V8 migration upgrade passes. This validates the implemented correction increment; allocation, final approval and ledger behavior remain planned.

Latest V7 result: **129 tests pass (31 unit/MVC + 98 PostgreSQL-backed), zero failures/errors/skips** through Java 17 `clean verify`. Fifteen new repayment scenarios cover exact proof submission/freeze, independent review, return/correct/resubmit, rejection, scope isolation, review races/replays, integrity versus negative-return handling, audit rollback and commit-time proof/state backstops. Source status width was corrected by V7 migration and V1–V7 upgrade passes. VERIFIED remains non-posting; scanner verdicts in workflow tests use a protocol fixture, with real-engine and production acceptance still pending. [Validation evidence](../../backend/VALIDATION.md).

Latest intake/evidence result (2026-11-21): **114 tests pass — 31 unit/MVC plus 83 PostgreSQL-backed, zero failures/errors/skips**, including V1–V6 migration, author/view scope, retry/correction races, immutable history/proof, receipt validation/quarantine/tamper checks, confirmed-rollback cleanup, uncertain-commit receipt preservation and authorization revocation during an out-of-transaction scan. Scanner verdicts use a deterministic protocol fixture; real-engine acceptance and human verification/approval/posting remain unimplemented/unverified. [Evidence and limits](../../backend/VALIDATION.md).

Latest runtime result (2026-11-21): Java 17 clean verification passed **90 tests (27 unit/MVC + 63 PostgreSQL-backed), no failures/errors/skips**, adding four private-management-port security checks. A separate real Docker/HTTPS smoke exercised migration/runtime credential separation, restricted grants, TLS verification, secure cookies, CSRF/session rotation, proxy-header defenses and PostgreSQL-dependent readiness. [Validation evidence](../../backend/VALIDATION.md) and [exact local/CI runbook](../../ops/README.md). GitHub hosted execution, production publishing/deployment and release scans/restore acceptance are not claimed. Earlier counts below are historical.

Current financial capture result (2026-11-19): **86 tests passed — 23 unit/MVC and 63 PostgreSQL-backed, zero failures/errors/skips**, through Java 17 Maven `clean verify`. Four financial-value tests and 19 bank/loan integration scenarios cover decimal exactness, SQL scopes/account privacy, retries/revocation, competing revisions, retained effective-dated terms/schedules, database ownership/immutability/deferred constraints, draft-only endpoints and audit rollback. Upgrade testing covers V1→V2→V3→V4. Earlier counts below describe prior increments. Payment/ledger/activation/closure and operational release controls remain unimplemented/unverified. [Full evidence and limits](../../backend/VALIDATION.md).

Status: foundation verification completed, wider business coverage planned. On 2026-11-19 Java 17 / Boot 4.1.2 Maven clean verification passed all 16 unit/service/security MVC tests and all 7 PostgreSQL integration tests. Flyway V1 and Hibernate user mapping were validated against PostgreSQL 17.12. Earlier environment access blockers were resolved through approved elevated execution. See `backend/VALIDATION.md` for evidence and limits. BRD §22 provides business acceptance criteria; the tables below map the wider planned coverage and do not claim unimplemented workflows are tested.

Latest account/session increment: **44 tests passed (19 unit/service/password/MVC + 25 PostgreSQL-backed), no failures/errors/skips** through `mvnw.cmd clean verify` on Java 17. New coverage includes non-web bootstrap, JSON login/CSRF/session fixation, credential setup/revocation, delegation/self-change controls, last-admin protection, audit snapshots/failure rollback and V1→V2 migration preservation. Financial workflows and deployment readiness remain unimplemented/unverified. See [runtime validation](../../backend/VALIDATION.md).

Latest group/member increment: **63 tests passed (19 unit/MVC + 44 PostgreSQL-backed), no failures/errors/skips**. The additional 19 scenarios exercise scoped SQL list/count/detail/history, contact privacy across roles/groups, Tamil data, people versus accounts, historical exit, nested-ID attacks, shared-person edits, database exclusions, concurrent joins, hierarchy cycles, relocation, state/version/DTO controls, audited rollback, positive edits and staff projection. Migration upgrade verification now covers V1→V2→V3. No financial behavior is claimed by these tests.

## Approved test baseline: JUnit 6

On 2026-11-19 the user explicitly approved JUnit 6 while reaffirming Java 17 and Spring Boot 4. Use JUnit 6 for both unit and integration tests, with versions managed by the selected Spring Boot BOM. [Framework 7 documentation](https://docs.spring.io/spring-framework/reference/testing/testcontext-framework/support-classes.html) requires JUnit Jupiter 6.0 or higher for SpringExtension. The previous JUnit 5 compatibility blocker is resolved.

No separate JUnit BOM override, isolated JUnit 5 test module, Java upgrade or Spring downgrade is required. Execute dependency and runtime verification on Java 17; documentation approval alone is not a passing build.

## Test layers

| Layer | Tools / scope | Evidence |
|---|---|---|
| Pure unit | JUnit 6, Mockito where useful; no application context | State transitions, policy evaluation, exact decimal arithmetic, injected clock |
| MVC/security slice | Spring Boot Test with compatible resolved engine | DTO validation, error format, session/CSRF, method authorization |
| PostgreSQL persistence | Testcontainers, production PostgreSQL major, Flyway | FKs/checks, immutable tables, numeric precision, versions, indexes and mappings |
| Full application | Spring Boot Test with compatible resolved engine, PostgreSQL container | Authentication → scope → financial transaction → report contracts |
| Migration | Empty and previous released schema with realistic data | Flyway checksum/upgrade, app validate, grants, rollback compatibility |
| Operational/security | CI scans, representative load, recovery drill | Deployment, secret handling, restore, export/upload and isolation evidence |

Use the real PostgreSQL engine for financial tests; H2 cannot demonstrate locking, numeric or database-grant behavior. Include a production-like restricted runtime DB identity and a separate migrator. Containers and tests must run on Java 17 in CI. The Boot BOM controls Mockito/Testcontainers unless an explicitly reviewed compatibility issue requires a change.

## Critical financial scenarios

- Submission and verification do not change ledger/balances. Only current verified revision can be approved. Returning/correcting preserves history and invalidates verification.
- Partial payments and multiple payments per installment conserve approved amounts under explicit fixture bank rules; no production allocation formula is inferred from a test example.
- Allocation components sum to payment; same-loan/currency checks; excessive scale, zero/negative, overflow and over-allocation are rejected without partial writes.
- Inject failure after decision, ledger, allocation, projection, audit and notification insertion; assert complete rollback each time. Required audit failure must abort approval.
- Same idempotency key/payload returns one result; changed payload conflicts; lost HTTP response followed by retry yields one posting. A different key cannot duplicate the original approval.
- Concurrent two approvers on the same submission produce one approval/posting. Concurrent different submissions for the same installment cannot over-allocate. Use separate transactions/connections with synchronization barriers, not sequential calls.
- Race approval against return/correction, scope revocation, schedule change, reversal and closure. Prove documented ordering and state outcomes; retry deadlocks/timeouts only with idempotent commands.
- Full reversal posts equal compensation, restores component dues once, preserves original audit/evidence and rejects repeated reversal. Closed-loan reversal stays blocked until policy exists.
- Ledger/allocations/projections reconcile; rebuilding a projection produces the same totals. Original/reversal/net reports do not double count.
- Due today/overdue cutoff, partial overdue amounts and grace policies tested with an injected Asia/Kolkata clock and UTC event instants. Bank settlement figures remain separately labelled.
- Closure fails for unresolved transactions, discrepancies or missing evidence; concurrent payment cannot bypass closure checks; closing loan leaves group active/history intact.

## Authorization and security matrix

For Admin variants, Leader, Member (when enabled), CO, Assistant and CRP test: no role, no permission, wrong group, expired assignment, future assignment, geography descendants on/off, inactive account and revoked permission. Include a user with a global read role plus a group-scoped approval role: approval outside that group must fail. Test self-approval after role reassignment and correction by another author.

Apply the matrix to single-record endpoints, nested IDs, pages/counts, search/autocomplete, dashboards, verification queues, exports, notifications and attachments. Mutate parent/child IDs independently. Member fixtures must never expose another person's PII. Test role-manager privilege escalation, global-scope grants, last-admin protection and grant invalidation.

Verify session fixation protection, login/reset throttling, CSRF before/after login/logout, missing/invalid tokens, cookie flags, CORS denial, idle/absolute expiry, password reset races and deactivation revocation. Exercise malicious filenames, MIME mismatch, oversized files, quarantined evidence, unauthorized download, CSV formulas, unsafe sort fields, mass-assigned statuses/actors and redacted errors/logs. Privacy tests cover bank references and evidence in export artifacts.

## BRD acceptance traceability

| BRD §22 criteria | Required verification |
|---|---|
| 1–3 | Group/member administration, leader assignments, guarded dynamic roles |
| 4–6 | All role/scope/self-record isolation paths, member login if enabled |
| 7–8 | Bank loan registration, retained terms and bank schedule validation |
| 9–11 | Submission/verification/approval transitions, rejects/returns, independent actors |
| 12–14 | Atomic postings, idempotency/races, reconciled due/overdue calculations |
| 15 | Configured reminders, dedupe, quiet hours and follow-up history |
| 16–18 | Evidence-backed closure, historical reports and append-only audit |
| 19 | Tamil/English error messages, Unicode data, Tamil-capable exports and formatting |
| 20–21 | Restore drill plus security/isolation/financial reconciliation suites |

## Performance and release gates

Client must agree concurrent users, group/loan/history volumes, peak approval/upload rates, maximum export sizes, latency percentiles, error budgets, RPO and RTO. A proposed load model uses realistic loan histories and mixed scoped reads/writes, not 500 simultaneous logins inferred from registered-user count. Measure query count/N+1, p95 latency, lock waits, connection pool saturation, heap, CPU, disk and backup impact on the target VPS. Start with small bounded connection pools and tune from evidence.

Release requires: verified managed dependencies on Java 17; passed critical financial and isolation suites; reviewed migration upgrade; Java 17 build/run verification; threat/dependency/secret scan triage; bank-approved calculation fixtures; successful database-plus-evidence restore; monitoring and rollback runbooks. Coverage percentages alone are insufficient. The initial architecture task executed documentation checks only; subsequent initialization checks must be reported separately.
