# Local HTTPS runtime and CI

V13 update: smoke uses explicit reconciliation capabilities to fetch the template, import a synthetic normalized loan-payment CSV, read source-record provenance and unmatched/candidate projections, verify no money was created or bank balance certified, and check SELECT-only grants on both new reconciliation views. Existing financial/security/quarantine/readiness checks remain. [V13 format and boundaries](../backend/BANK_RECONCILIATION.md).

The runtime-grant job now explicitly grants **SELECT only** on `effective_repayment_allocations`, because PostgreSQL's `pg_tables` table-grant query does not enumerate views. Smoke asserts SELECT is present and INSERT/UPDATE/DELETE are absent on this reviewed projection. Matching migration and runtime grants must complete before starting the V12 image; no schema CREATE, TRUNCATE or migration-history access is added.

V12 update: smoke expects V1–V12 and checks zero reversed/net receipts plus the missing-authority reversal-request gate. Existing final approval, loan approval, session/TLS/quarantine and DB readiness checks remain. Positive evidence-backed reversal is covered by PostgreSQL integration tests using the scanner protocol fixture; no real-engine positive reversal is claimed by this smoke. [V12 contract](../backend/PAYMENT_REVERSALS.md).

V11 update: HTTPS smoke expects V1–V11, checks financial projections before any payment posting, verifies that final review rejects an account lacking organization REPAYMENT_APPROVE, and retains the existing loan approval/TLS/session/quarantine checks. Positive payment posting is covered by PostgreSQL-backed tests with a scanner protocol fixture; smoke does not claim real-engine positive posting. [V11 contract](../backend/PAYMENT_POSTING.md).

V10 update: current smoke expects the V1–V10 migration chain. New manual allocation plans are validated by PostgreSQL integration tests, including scan-dependent paths using a protocol fixture; the HTTPS smoke retains the real receipt-quarantine submission gate and does not claim positive allocation preparation with a real scan engine. [V10 contract](../backend/ALLOCATION_PLANS.md).

V9 update: the disposable HTTPS smoke now selects MANUAL allocation during registration, captures a bank schedule, performs Admin loan approval, checks ACTIVE status and reads the retained approval. Its synthetic bootstrap explicitly receives `LOAN_APPROVE` and schedule capture permissions; normal bootstrap grants remain unchanged. Official payment approval, allocations and ledger are still absent. [Loan approval contract](../backend/LOAN_APPROVAL.md).

This is a development/verification environment for the current backend, not a VPS production deployment. It contains no Angular project. V11 supports controlled final payment approval and receipt-control posting as documented above; the smoke uses synthetic records and does not positively post a payment. Java stays **17**, Boot **4.1.2**, tests **JUnit 6**. Use Linux containers with Docker Compose v2, a JDK 17 build environment, Python 3 and OpenSSL. No Python package installation is needed.

## Build and smoke-test

From `backend/`, select your JDK 17 and run the Maven Wrapper:

```powershell
$env:JAVA_HOME = 'C:/Program Files/Java/jdk-17'
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
.\mvnw.cmd -B -ntp clean verify
```

Then from the repository root:

```text
python ops/smoke.py
```

Linux uses `sh ./mvnw -B -ntp clean verify` and `python3 ops/smoke.py`. The Dockerfile consumes the verified JAR and a compiled JDK-only health probe; it deliberately does not download/build different application code inside the image. Rebuild the JAR before rebuilding the image after a source change.

The smoke script creates its own random `shg-smoke-*` Compose project, image tag, secret directory and disposable database. It verifies the server certificate using its generated local CA certificate, not a TLS bypass. It explicitly bootstraps a synthetic temporary-password account only in that disposable database. Tests cover migration completion/runtime grants, private ports, HTTPS recognition, cookie flags, login session rotation, mandatory password change, CSRF refresh/rejection, inaccessible management/docs, spoofed forwarding headers and database-dependent readiness. It removes only that project's containers, volume, image tag and generated files in `finally`. It does not prune Docker or touch existing projects. Failed cleanup prints the exact project needing operator attention. Check logs under your chosen command redirection; no credential values are intentionally printed.

## Persistent local development

The current smoke explicitly selects extra permissions only for its synthetic disposable administrator, creates synthetic bank/loan/intake records, and uploads a PNG receipt through real HTTPS multipart parsing. It verifies that the runtime evidence volume is writable, the receipt remains quarantined with no scanner, and mandatory proof readiness is not satisfied by an unscanned file. Normal local bootstrap still defaults to three administration capabilities only. No official repayment or ledger posting occurs.

From the repository root after the Java 17 build:

```text
python ops/prepare_local.py
docker compose build backend
docker compose up -d nginx
docker compose ps -a
```

API base: `https://localhost:8443/api/v1`. Only Nginx is published, on host loopback. There is no homepage/SPA; `/` returns 404. To verify with curl, use `curl --cacert .local/tls.crt https://localhost:8443/api/v1/auth/csrf`. Trust this local certificate only for local development. It expires after two days; remove the two local TLS files and rerun preparation to renew them. The script never overwrites existing passwords or certificates. Do not change database secret files independently of database role-password rotation; initialization runs only on an empty database volume.

The preparation script generates separate random PostgreSQL administrator, migrator, runtime and bootstrap passwords without displaying them. `.local/` is Git-ignored. On POSIX, its directory is owner-only; individual file mounts are readable by non-root container UIDs. Compose file-backed secrets do not remap file ownership/mode. On Windows, protect the secret directory with your user ACL; POSIX mode settings alone do not establish an ACL. These are synthetic local credentials, never production secrets. `SHG_LOCAL_DIR` can point to a private directory outside the checkout; set it consistently for preparation and every Compose command. Set `SHG_HTTPS_PORT` to change the loopback host port and `SHG_IMAGE_TAG` to choose the local application tag.

The proxy subnet is explicitly `172.30.88.0/29`, with Nginx at `172.30.88.2` and a matching exact trusted-proxy expression in `application-container.yml`. Run one instance of this template at a time. If that subnet overlaps your networks, change both the Compose network and the application's trusted-proxy setting, rebuild, and repeat the smoke test. Do not broaden trust or publish backend/management/database ports to work around a conflict. Nginx discards client-supplied forwarding headers and supplies its observed client address and HTTPS scheme. It accepts `localhost` Host values only. It never proxies management, Swagger, arbitrary files or SPA fallback.

## Database lifecycle and account bootstrap

Startup order is:

```mermaid
flowchart LR
    P[PostgreSQL ready] --> M[One-shot Flyway migration]
    M --> G[Grant runtime DML]
    G --> B[Backend readiness]
    B --> N[Nginx HTTPS]
```

The initial PostgreSQL script creates distinct `shg_migrator` and `shg_app` logins without superuser/create-role/create-database rights. The migrator owns the database/schema; the database administrator installs `btree_gist`. Migration runs as a non-web Java process, applies/validates Flyway and Hibernate mappings, then exits. Runtime starts with Flyway disabled and has DML grants on application tables, no schema CREATE and no migration-history access. Runtime has no TRUNCATE grant. Database append-only triggers still protect audit and financial snapshots from UPDATE/DELETE. The database administrator and schema owner remain privileged identities; these controls do not protect against them.

Each upgrade must complete the migration job and runtime-grant job **before** starting the matching backend image. For a stopped local stack, `docker compose up -d nginx` runs that dependency chain. For deliberate updates to a running development stack, stop the application/proxy first, recreate the one-shot migration/grant jobs with the new image, then start the backend/proxy. Do not use `--no-deps` to skip required migrations. Concurrent migration processes, zero-downtime schema compatibility and production release orchestration require a reviewed release runbook.

No account is created by normal startup. After the local stack is ready, explicitly run:

```text
docker compose --profile bootstrap run --rm --no-deps bootstrap
```

The default local login is `local-admin`; the password is in the local `bootstrap_password` file. Bootstrap requires an empty account store, is non-web, and grants only USER_MANAGE/ROLE_MANAGE/GROUP_ASSIGN. Change the temporary password through the existing API. Adding bank/group/loan capabilities requires explicit operator selection as documented in [AUTHENTICATION.md](../backend/AUTHENTICATION.md); there is no automatic Admin bypass. Do not share bootstrap credentials through source or logs. Repeating bootstrap against an initialized account store must fail.

`docker compose down` removes this local project's containers/networks but retains database/evidence/signature volumes. `docker compose down --volumes` intentionally destroys this development database and stored receipts; use it only when you want to discard those records. No script automatically deletes a persistent `shg-local` database.

## Readiness and restrictions

The `container` profile moves management to `127.0.0.1:9090` **inside the backend container**, exposes health only, hides details and includes PostgreSQL in readiness. A narrow security exception allows only GET health/liveness/readiness on that port. It cannot grant access on the application port. The JDK-only Docker health probe needs no curl/wget package and creates no browser sessions. Startup gates Nginx on readiness; Docker health status does not automatically restart unhealthy containers. Operational recovery/alerting remains deployment work.

Application and Nginx use numeric non-root users, read-only root filesystems, dropped capabilities, no-new-privileges and bounded writable `/tmp`. PostgreSQL persists to its own named volume and uses the official image's normal privilege drop. Images are pinned by digest. The Java base is a Java 17 JRE; rebuild and review pins regularly for security fixes. Local HTTP to the private database/backend is confined to Docker networks; production DB TLS and host firewall policy remain release work. Process-local sessions are lost when the backend restarts.

## Private payment proof and optional scanner

The V7 smoke now also attempts submission with its unscanned synthetic receipt and requires `PAYMENT_PROOF_REQUIRED` instead of creating a request. [PAYMENT_REVIEW.md](../backend/PAYMENT_REVIEW.md) describes the real non-posting submission/independent-review APIs; the default smoke has no malware engine, so positive verification is covered by the PostgreSQL integration protocol fixture. No approval or official posting is performed.

Compose now mounts the private named `evidence` volume for the backend; the image initializes its directory as UID 10001 with private permissions. Include this volume with database backups and manifests. The backend accepts bounded PNG/JPEG/PDF proof through scoped APIs and never serves quarantined/rejected content. Set `SHG_EVIDENCE_SCANNER_HOST=clamav` and run `docker compose --profile evidence up -d` to start the optional pinned ClamAV engine, or configure a trusted private scanner endpoint. No scanner port is published. The scanner needs signature downloads, startup time and additional resources; its real-engine acceptance/signature-update/restore checks remain production gates. The default smoke deliberately leaves the scanner unconfigured and tests fail-closed behavior; integration tests use a deterministic protocol fixture. [Full upload and draft contract](../backend/REPAYMENT_INTAKE.md).

## GitHub Actions workflow

`backend-ci.yml` runs Java 17 Maven clean verification, including mandatory Docker/Testcontainers tests, then the isolated Compose HTTPS smoke. It retains test reports and the tested JAR. It has read-only repository permissions, pinned action commits, no persisted checkout credentials, bounded job time and no deployment/publishing secrets. It uses `pull_request`, not privileged `pull_request_target`. It does not publish an image, create a live account or deploy to a VPS. Dependabot proposes Maven, action and Java 17 base-image updates; review every change and do not auto-merge financial or stack changes. Compose PostgreSQL/Nginx digest refresh remains manual. The hosted workflow is only exercised after pushing the workflow to GitHub; a local equivalent is not a hosted-run result.

Before production: confirm bank/security policies; complete evidence, payment/ledger and remaining modules; define public hostname and trusted TLS certificates, DB TLS/secret rotation and external backup storage; implement measured restore, vulnerability/dependency/secret/image scanning, resource/load testing, monitoring, protected GitHub release environments and reviewed migration/rollback/recovery procedures. No production credentials, DNS, SSH deployment or publishing is configured here.

Implementation references: [Compose secrets](https://docs.docker.com/compose/how-tos/use-secrets/), [service dependency ordering](https://docs.docker.com/compose/how-tos/startup-order/), [Spring Boot server properties](https://docs.spring.io/spring-boot/4.1/appendix/application-properties/index.html), [GitHub Actions secure use](https://docs.github.com/en/actions/reference/security/secure-use). The specific topology and tests are this project's implementation, not a claim of production approval.
