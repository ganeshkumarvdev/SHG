# Backend validation

V9 Docker Compose HTTPS smoke passes: migration level 9, Admin-selected MANUAL allocation at registration, bank schedule capture, atomic Admin approval/activation and retained approval read-back, restricted runtime grants, TLS/CSRF/session controls, private receipt upload/quarantine and DB-dependent readiness. The script cleaned up its disposable resources. Real ClamAV engine behavior, final payment approval and financial posting are outside this smoke's coverage.

Latest V9 result (2026-11-22): Java 17 Maven `verify` passes **140 tests: 31 unit/MVC and 109 PostgreSQL-backed integration tests**, zero failures/errors/skips. An initial clean build passed the preceding 138-test set; the final run includes two additional approval race/revocation scenarios. The loan suite now has 28 scenarios. Coverage includes Admin-selected mode at registration, multiple independently approved loans per group, scoped history, group-only authority denial, retained policy versions, automatic-rule gating, missing/stale/future source rejection, inactive lenders, idempotent approval, fresh authorization before replay, competing approvals, frozen approved context, audit rollback and deferred activation backstops. Sequential V1–V9 migration upgrade passes. See [the exact V9 loan contract and remaining financial gates](LOAN_APPROVAL.md). Earlier validation entries below describe earlier increments.

V8 disposable Docker Compose HTTPS smoke also passes: migration level 8, restricted runtime grants, TLS/CSRF/session controls, private receipt upload/quarantine and database readiness. Temporary smoke resources were cleaned up. This smoke does not exercise a real ClamAV engine or financial posting.

Latest V8 correction result (2026-11-21): Java 17 `clean verify` passes **131 tests: 31 unit/MVC and 100 PostgreSQL-backed integration tests**, with zero failures, errors or skips. V1–V8 upgrade passes. Manager corrections preserve authorship and immutable facts; service and database prevent any facts contributor from verifying the payment. Cross-group permission isolation and stale-state edit rejection pass. This increment does not implement final approval, allocation policies, loan activation or ledger posting. Client-confirmed requirements and remaining calculation decisions are recorded in [the workflow addendum](../docs/architecture/CLIENT_WORKFLOW_CLARIFICATIONS.md).

## Current result: non-posting submission and independent review — 2026-11-21

Java 17 Maven `clean verify` completed with **BUILD SUCCESS: 129 tests passed — 31 unit/MVC and 98 PostgreSQL-backed, zero failures/errors/skips**. V1–V7 fresh/upgrade migration, Hibernate mappings and the executable JAR were verified. The repayment suite now has 35 scenarios (15 new); earlier counts below are historical.

New coverage exercises clean current-revision proof selection, frozen submitted facts/receipt lists, independent verification without balance/loan mutation, administrator self-review denial with a database backstop, return/correct/new-proof/resubmit history, queue count/paging/group isolation and per-permission scope pairing, explicit rejection authority, immutable/terminal rows, competing reviewers, current-authorization idempotent replay, changed bank context/hash tampering versus safe return for correction, audit-failure atomicity for request/decision state, nested proof substitution and rejected mass-assigned approval. A commit-time test publishes a proofless request in an otherwise valid transaction and confirms the explicit mandatory-proof constraint aborts it; another direct SQL check rejects a human decision without matching parent state.

The first run caught the legacy VARCHAR(20) draft-status limit for RETURNED_FOR_CORRECTION. V7 now widens it to VARCHAR(30); the complete corrected lifecycle passes. Existing V1–V6 migrations were not edited. Services and PostgreSQL preserve request/fact/proof/decision identities, current authorization and transaction ordering. No approval/ledger/allocation table or official balance mutation was added. This implementation supports non-posting review on DRAFT/ACTIVE loan capture and blocks new requests/reviews on settled/closed loans; VERIFIED does not activate a loan or mean APPROVED. [Exact policy and API](PAYMENT_REVIEW.md).

Scanner-backed workflow integration uses the existing deterministic ClamAV protocol fixture; real malware-engine acceptance and production restore/scanning/release gates remain outstanding. No production account, financial posting or deployment was performed.

The real HTTPS Docker smoke also passed against the tested V7 JAR: fresh migration/restricted runtime, session/CSRF/proxy controls, private multipart receipt upload with mode 0600, quarantined download denial, explicit unavailable-scanner behavior, and **409 PAYMENT_PROOF_REQUIRED from the new submission endpoint** for unscanned proof. DB-dependent readiness and isolated project/volume cleanup passed. Positive review lifecycle coverage is the PostgreSQL/MockMvc integration suite, not a live-engine HTTPS approval test. Logs: `target-submission-verification.log` and `target-review-compose.log` (generated/ignored).

## Earlier result: repayment intake and mandatory private proof — 2026-11-21

Java 17 Maven `clean verify` completed with **BUILD SUCCESS: 114 tests passed — 31 unit/MVC and 83 PostgreSQL-backed, zero failures/errors/skips**. V1–V6 fresh/upgrade migration and the executable JAR were verified. The new `RepaymentIntakeSecurityIT` adds 20 scenarios, `EvidenceValidationTest` adds three, and `EvidenceCommitOutcomeTest` verifies that uncertain commits retain potentially referenced receipts. Earlier counts below are historical.

Coverage includes own-draft versus explicit group-view scope before paging/count/detail, cross-role scope isolation, retained corrections and changed bank context, cancellation/retry after closure, duplicate/concurrent HTTP capture, competing corrections, exact/positive money and DTO/CSRF validation, nested-ID/FK/immutable-history defenses, initial-revision and audit rollback, mandatory current-revision proof readiness, valid PNG/JPEG/PDF transport handling, MIME/path/size/image validation, quarantine/download headers, clean/rejected/unavailable scanner responses, proof invalidation after facts change, blob/hash tampering, immutable file/scan records and confirmed-rollback cleanup. Collision/uncertain-commit tests preserve potentially referenced blobs. A concurrency test blocks a scan while another guarded write succeeds, revokes the author's assignment, and confirms no clearance is committed after revocation.

The malware integration tests use a deterministic private **ClamAV protocol fixture**, not a real malware engine. The optional pinned ClamAV container is prepared but real-engine/EICAR/signature-update acceptance was not executed. Technical upload readiness is not human verification. The client confirmed mandatory screenshot/image/PDF/receipt proof and intended Admin/SHG Leader/Assistant verifier categories; self-verification and final approval authority remain pending. All payment intake remains DRAFT/CANCELLED with no official posting, allocation or balance effect. [Exact contract and remaining gates](REPAYMENT_INTAKE.md).

The final real HTTPS Docker Compose smoke also **passed** against the tested JAR: V1–V6 migration/restricted grants, actual multipart PNG receipt capture, private volume writes, Linux blob mode **0600**, quarantine-only download denial, the explicit unavailable-scanner error and unsatisfied mandatory proof readiness, plus the existing TLS/cookie/CSRF/session/proxy and database-readiness checks. It used only synthetic records and cleaned its own random database/evidence volumes and secret files. Logs: `target-repayment-verification.log` and `target-repayment-compose.log` (generated and ignored). No production deployment or hosted GitHub run was performed.

## Earlier result: CI/container foundation — 2026-11-21

Java 17 `mvnw.cmd -B -ntp clean verify` completed with **BUILD SUCCESS: 90 tests passed — 27 unit/MVC and 63 PostgreSQL-backed; zero failures, errors or skipped tests**. The four new health-security tests verify the private management GET exception, application-port denial, other-management-path denial and unsafe-method denial. Existing account, scope, group/member, bank/loan/schedule and migration-upgrade suites still pass. The generated JAR includes the one-shot migration runner and JDK-only container readiness probe; no application dependency was added and the fixed stack remains unchanged.

An actual Docker Compose run built the image from the tested JAR, initialized PostgreSQL 17.12 with distinct schema/runtime logins, applied V1–V4 in a non-web migration process, granted restricted runtime DML, started a non-root read-only backend and served TLS through non-root Nginx on host loopback. The final disposable HTTPS smoke passed certificate validation, Secure/HttpOnly host-prefixed cookie flags, anonymous denial, CSRF enforcement/rotation, temporary-password setup and session revocation/relogin, session-ID rotation, rejection of forged proxy-address/scheme and unexpected Host headers, hidden management/docs, no published application/DB ports, non-root/read-only runtime inspection, password-file rather than password-environment injection, zero automatic login accounts, schema/history privilege restrictions and failed readiness after stopping PostgreSQL. Only synthetic temporary accounts/databases were used, and the script cleans up its own random project/volume/files. The final run completed successfully with the added assertions.

The first attempts identified an OpenSSL host-config lookup issue, a collision between the dynamic backend address and Nginx's fixed trusted address, and an internal-only proxy network that could not publish its HTTPS listener. These were corrected with explicit local certificate configuration, a separate dynamic IP pool and a proxy bridge with only localhost HTTPS published. The database network remains internal. Maven/Compose logs are generated as `target-container-verification.log` and `target-compose-smoke.log` and are Git-ignored.

GitHub Actions and Dependabot configuration are prepared locally. **A hosted workflow run, registry push and VPS deployment have not been executed.** Vulnerability/secret/image scanning, production TLS/DB TLS, backups/restore and protected release orchestration remain release gates. Financial activation/approval/ledger remains unimplemented pending bank rules. See [operational runbook](../ops/README.md); earlier results below describe prior increments.

## Earlier result: banks, draft loans and captured schedules passed — 2026-11-19

Java 17 `mvnw.cmd -B -ntp clean verify` completed with **BUILD SUCCESS**: **86 tests passed — 23 unit/service/value/password/MVC and 63 PostgreSQL-backed, zero failures/errors/skips**. Boot 4.1.2, JUnit 6, PostgreSQL 17.12, Flyway V1–V4, JPA mappings and the executable JAR build were verified. Reports are under `target/surefire-reports` and `target/failsafe-reports`; the latest command output is `target-loan-verification.log` (generated/ignored).

The new `FinancialFactsTest` has four passing scenarios for exact decimal-string serialization, rejected numeric/negative/exponent/overprecision/overflow inputs, exact versus unknown schedule breakdowns, and bank rate/disbursement metadata consistency. `BankLoanSecurityIT` adds 19 passing scenarios for SQL-scoped count/paging/detail, cross-group account-reference privacy, raw-reference exclusion from audit/replay payloads, exact maximum NUMERIC persistence, draft-only lifecycle, DTO/money/header validation, durable retry conflict/replay/revocation, concurrent identical retries, future-effective retained terms, bank schedule capture, invalid-breakdown/duplicate-row rejection, nested cross-loan IDs and composite foreign keys, snapshot mutation/truncation rejection, audit-failure atomicity for loans and schedules, organization-only bank writes, stale master versions, scoped write denial, competing term revisions, retained schedule correction and deferred initial-terms/local-reference constraints. A final focused `verify` rerun passed all 23 financial tests after strengthening the duplicate-installment fixture to use otherwise valid rows; output is in `target-loan-focused-verification.log`.

Migration testing applies V1→V2→V3→V4 while preserving prior user hashes and audit history. The initial 83-test run passed; after adding the final three financial constraint/concurrency tests, the complete clean build passed all 86. No application logic changed after that build. Source references are captured text, not validated documents. There is no loan activation, payment/ledger/balance, allocation, reconciliation or closure implementation, and these tests do not establish production readiness. No production database, live account or frontend was created. [Current financial capture contract and remaining gates](BANKS_AND_LOANS.md).

## Earlier result: geography, groups and members passed

Java 17 `mvnw.cmd -B -ntp clean verify` completed with **BUILD SUCCESS**: **63 tests passed — 19 unit/service/password/MVC and 44 PostgreSQL-backed; zero failures, errors or skipped tests**. PostgreSQL 17.12 / Flyway V1–V3 / Hibernate mappings and the executable JAR build were verified. The V1→V2→V3 upgrade test preserves prior user/audit history.

The new `GroupMemberSecurityIT` suite has 19 passing scenarios covering SQL-scoped pagination/counts/details, sibling geography isolation, contact redaction across roles/groups, Tamil names, duplicate mobile numbers without account creation, retained membership exit, nested-ID substitution, hidden-person attachment, shared-person update protection, duplicate/concurrent enrollment, database exclusion/cycle/type constraints, relocation authority, state/version/validation boundaries, mass-assignment rejection, audit-failure rollback, positive profile/contact edits and a scoped staff read projection.

Required PostgreSQL `btree_gist` support was installed through V3 in disposable test databases. Scope reads hold a shared policy lock and mutations take the exclusive counterpart. Contact data does not enter the general operational audit snapshots. No active-membership limit, automatic group closure, duplicate-person identifier or interest/allocation formula was invented. Concurrent cross-group enrollment defaults to UNCONFIRMED and fails closed pending client choice. [Current contracts and policy gates](GROUPS_AND_MEMBERS.md).

No production database, live account or frontend was created. Financial modules remain unimplemented. Earlier results below are retained as history.

## Earlier result: account/session administration passed

Java 17 `mvnw.cmd -B -ntp clean verify` completed with **BUILD SUCCESS** after the account/session increment. **44 tests passed: 19 unit/service/password/MVC tests and 25 PostgreSQL-backed tests; 0 failures, 0 errors, 0 skipped.** Testcontainers used PostgreSQL 17.12 and JUnit Platform 6.0.3. The executable JAR was rebuilt. Reports remain under `target/surefire-reports` and `target/failsafe-reports`.

New verified behavior: non-web password-file bootstrap creates one audited, temporary-password administrator and closes its context; repeat bootstrap is refused; JSON login requires CSRF, rotates a valid browser session, invalidates its previous token and stores no password hash in the session identity. Password changes, activation/version changes and role grants/revocation invalidate sessions. Temporary-password accounts cannot administer data. Absolute expiry, generic credential errors, UTF-8 byte limits, database throttling, delegation ceilings, self-change denial and last-administrator protection are covered.

Administration read/write routes expose safe DTOs, bounded lists and reviewable role-scope metadata. Tests confirm role permission/audit atomicity by deliberately rejecting an audit insert and checking the permission change rolled back. Audit snapshots retain old/new permission state and actor authority without credentials. V1→V2 upgrade testing preserves existing user hashes/audit history and adds the setup requirement; clean-schema application startup validates both migrations and Hibernate mappings.

The bootstrap command, HTTP tests and upgrade tests used isolated disposable databases and synthetic credentials. **No live administrator account, production database migration or deployment was performed.** Password reset delivery, MFA, privilege-policy client sign-off, production runtime DB grants/TLS and the remaining operational gates are documented in [AUTHENTICATION.md](AUTHENTICATION.md). Unimplemented business/financial routes remain closed. Results below describe earlier increments.

## Earlier result: identity/scope foundation

After enabling elevated execution for Docker/build access, Java 17 Maven `clean verify` completed with **BUILD SUCCESS**. Surefire executed **16 unit/service/security MVC tests**, and Failsafe executed **7 integration tests** against an ephemeral **PostgreSQL 17.12** container: **23 passed, 0 failures, 0 errors, 0 skipped**. Reports are generated under `target/surefire-reports` and `target/failsafe-reports`.

Flyway validated and applied V1 to an empty database; Hibernate validated the user mapping and the full application test context started. Database assertions cover role-bound scope isolation, explicit geography descendant expansion, disabled accounts/roles, scope expiry, seeded catalogue counts, and rejection of audit updates. The executable `target/shg-backend-0.0.1-SNAPSHOT.jar` was built. This validates the current foundation, not unimplemented authentication or financial workflows.

The first Docker-backed attempt exposed PostgreSQL rejecting the host JVM timezone alias `Asia/Calcutta`. Fixed the application entry point to select UTC before startup, and set the Surefire/Failsafe test JVM timezone to UTC. An integration assertion verifies the database session timezone. Business-date handling remains a separate explicit Asia/Kolkata policy.

Generated the standard Maven Wrapper **3.3.4**, pinned to **Maven 3.9.12**. `mvnw.cmd -version` confirmed Java 17.0.12 and Maven 3.9.12. Docker reported no running containers after Testcontainers cleanup. Java/Boot versions and public-route restrictions were not broadened. The local JDK patch is not a production patch recommendation.

Docker/build commands work through approved elevated execution; the restricted sandbox itself still has narrower access. The earlier missing-dependency, cached-JAR and Docker access failures below are historical and no longer block this approved execution path. No production database was migrated.

## Prior identity/scope increment (historical)

Added Flyway V1 for users, roles, BRD permissions, effective-dated user-role grants, role-bound group/geographical/organization scope, group/geography identities and append-only audit storage. Added read-only JPA user persistence, account/group metadata contracts, a database-backed scope-grant query and a service-level access evaluator. No HTTP route was opened; login and account/grant mutation APIs remain unimplemented. No accounts or entitlements are seeded.

Validation performed:

- Maven `dependency:build-classpath` succeeded offline against the existing local repository: the earlier missing-dependency blocker has cleared.
- Maven `test` passed Java 17 enforcement and reached compilation but failed on a cached Spring JAR access error. A clean Maven verify/package pass is not claimed.
- Direct Java 17 compilation produced classes for main and test sources but also emitted a JDK ZIP-filesystem `AccessDeniedException` during compiler resource cleanup. This diagnostic remains unresolved.
- A standalone JUnit Platform **6.0.3** launch then executed all **16 unit/service/security MVC tests: 16 passed, 0 failed, 0 skipped**. It used the compiled outputs and Maven-resolved test classpath. The MVC test context started Spring Boot 4.1.2 on Java 17.0.12. This is test-execution evidence, not a successful Maven lifecycle or full application startup against PostgreSQL.
- Nine additional plain-JDK assertions of the core policy passed; these are supplemental and are not counted as JUnit tests.
- The PostgreSQL `IdentityScopeIT` suite is written and compiled, but has not executed. Docker still reports named-pipe permission denied after the user explicitly authorized access. No Docker permissions/system settings were changed, and no database migration was executed against a live database.

Next validation: restore OS-level Docker pipe access and normal Maven/compiler access to cached JARs, then run `mvn clean verify` on Java 17. The PostgreSQL integration suite must pass before V1 or the service is considered runtime-verified. Standard Maven Wrapper generation remains pending. Earlier initialization observations below are retained as history.

## Initial scaffold scope (before the identity/scope increment)

Maven backend scaffold, Java 17 enforcement, Boot 4.1.2, Boot-managed JUnit 6/Mockito/Testcontainers dependencies, PostgreSQL/Flyway/JPA/validation configuration, disabled uploads/docs, deny-by-default security and MVC security regression tests. The original BRD is unchanged; architecture documents record the user's JUnit 6 decision.

No business controllers, entities, repositories, financial services or Flyway schema migrations were added. Authentication/RBAC are not complete. The scaffold is not production-ready.

## Initial environment observations

- Installed JDK 17.0.12 was selected explicitly for the Maven attempt. Default shell Java is 21; global configuration was not changed.
- Maven is not on PATH; a cached Maven 3.9.12 installation was used explicitly. A standard Maven Wrapper is still to be generated/pinned once its plugin/distribution is accessible.
- Docker CLI exists, but the engine is unavailable; PostgreSQL/Testcontainers runtime validation cannot run here.
- Maven Central connectivity failed. Offline Maven verification with an explicitly selected existing repository resolved the project model but stopped on unavailable dependency artifacts, including Jackson 2.21.7, webjars-locator-lite 1.1.5, Boot security-test/testcontainers 4.1.2 and Testcontainers PostgreSQL 2.0.5.

## Initial verification outcome

`mvn -o -B -ntp verify` with the explicitly selected cached repository: **failed during dependency resolution**. No compilation, test execution, database migration, application startup or packaged-JAR verification completed. Missing dependencies were not replaced with older cached versions. No external cache files, system Java settings or Docker settings were intentionally changed.

Static checks: POM XML parses; Java release and Boot version declarations match the approved baseline; referenced test annotation exists in the cached Boot Web MVC test JAR. These checks do not substitute for a successful Maven build.

## Original validation plan

With JDK 17, Maven 3.9.x and Maven Central access, run `mvn clean verify` from `backend/`. Generate and commit the standard Maven Wrapper using the chosen Maven release. Inspect the effective dependency tree to confirm Framework/Security 7 and Jupiter 6. Start Docker and add the PostgreSQL/Flyway integration smoke test with the first schema migration. Configure development DB credentials outside source control, and verify startup. Pin a patched JDK 17 distribution for CI/deployment; the locally installed patch level is not a production recommendation.
