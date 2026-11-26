V16 scheduler is opt-in using SHG_REMINDERS_SCHEDULER_ENABLED=true on the servlet backend service; SHG_REMINDERS_WORKER_DELAY_MS defaults to 60000. Migration/bootstrap applications do not start the worker. Explicit scoped enrolments are also required. Competing replicas serialize/recheck due work in PostgreSQL; every enrolment commits independently. See [operational limits](../../backend/SCHEDULED_REMINDERS.md).

# Deployment architecture

V13 adds two reviewed read projections, active_bank_reconciliation_matches and reconciliation_ledger_events. The runtime grant job now includes SELECT only for them alongside the net-allocation view. HTTPS smoke imports a synthetic normalized CSV using explicit reconciliation capabilities, reads source-row provenance/candidates/unmatched summary and checks all projection DML is denied. No bank adapter, publishing or production deployment is enabled.

V12 adds a reviewed net-allocation SQL view. The runtime grant job allowlists SELECT on that view separately from table DML grants; INSERT/UPDATE/DELETE on the view are not granted. HTTPS smoke checks these privileges and the net financial projection under the restricted application login. Existing no-DDL/no-TRUNCATE/no-migration-history restrictions remain in force. [Current runbook](../../ops/README.md), [reversal contract](../../backend/PAYMENT_REVERSALS.md).

Status: target operational architecture based on BRD §§19–20, with a local verification subset now implemented (2026-11-21). [ops/README.md](../../ops/README.md) is the exact current runbook. Root `compose.yml`, backend Dockerfile, pinned-image Nginx/PostgreSQL configuration and a pinned-action GitHub CI workflow now exist. They provide loopback-only local HTTPS, private application/database networks, non-root read-only application/proxy containers, secret-file mounts, a one-shot migration followed by runtime DML grants, and loopback-only DB-dependent readiness. Runtime has no DDL or migration-history access. No production DNS, trusted public TLS, publishing, SSH/VPS deployment, backup infrastructure or frontend is configured. The remaining sections describe the broader production target, not delivered release controls.

The local proxy has a fixed exact trusted address outside the dynamic IP allocation pool; Nginx overwrites incoming forwarding headers. CI runs Java 17 Maven verification and the synthetic disposable Compose HTTPS smoke, retaining reports/JAR without deployment credentials. Hosted GitHub execution requires pushing the workflow; local execution is not a hosted-run result. Dependency-update PR configuration does not replace vulnerability/secret/image scanning and production restore/release acceptance.

```mermaid
flowchart TD
    G[GitHub Actions: verify and build] --> R[Registry: immutable application image]
    R --> D[Approved deployment over restricted SSH]
    subgraph VPS
      N[Nginx: TLS and Angular static assets] --> A[Java 17 Boot container]
      A --> P[(PostgreSQL private network)]
      A --> V[Private evidence volume]
      M[One-off Flyway migration job] --> P
    end
    D --> M
    D --> A
    P --> B[Encrypted off-host backup storage]
    V --> B
    A --> O[Restricted logs and monitoring]
```

## Runtime layout

Nginx exposes 443, redirects 80 to HTTPS, serves the separate Angular 20 build and proxies `/api` without SPA fallback on API errors. Spring Boot and PostgreSQL are reachable only over private Docker networks; do not publish database or management ports publicly. Health checks distinguish process liveness from database-dependent readiness. Trust proxy headers only from Nginx. Restrict HTTP request/body size, upstream timeouts and upload rates consistently with application limits.

Docker Compose runs pinned images under non-root users where supported, with resource limits, persistent database/evidence volumes, least-privilege filesystem access and controlled restart behavior. Never store durable evidence only in a container writable layer. A Java 17 JVM image is required; no native image requiring a newer JDK. Separate environment secrets from images and source; restrict host file permissions and backup key access. Nginx must not serve the evidence volume directly.

Initial one-instance application and process-local sessions imply users log in again after restart/deploy. Multiple instances require a shared session store, shared evidence storage, cross-instance permission invalidation and coordinated scheduled jobs. A single VPS remains a single failure domain; containers do not provide high availability.

## CI and delivery proposal

1. PR checks: Java 17 Maven wrapper validation, dependency resolution, JUnit 6 unit/integration/security/financial suites, Flyway clean/upgrade validation, code/dependency/secret/image scans and OpenAPI drift checks.
2. Build the immutable runtime image from the tested commit; identify by digest and commit SHA, generate dependency inventory and retain test results. Do not deploy mutable `latest` tags.
3. Protect production environment/release branch and deploy credentials. Restrict GitHub token permissions; use reviewed pinned action versions. Deploy only tested releases, with the environment's configured approval gate.
4. Check backup readiness and disk capacity; run one Flyway migration job using temporary migration credentials. Application runtime never has schema-owner rights. Fail deployment on migration validation failure.
5. Start new app image, run readiness and safe authentication/scoped-read smoke checks, then switch traffic or complete controlled maintenance rollout. Financial smoke tests use an isolated test environment, not synthetic production payments.
6. Confirm error/latency/lock-wait health and retain previous image/config. Audit deployment actor, version and migration range.

Angular remains a separate project/build; this document defines hosting integration only. No frontend is created here. Environment configuration covers database URL/credentials, trusted proxy/origins, cookie security, business timezone, evidence paths/limits, reset delivery, log levels and monitoring. Unknown financial policy must not silently default on production startup.

## Migration and rollback

Flyway exclusively owns database structure; Hibernate validates. Prefer additive migrations and backward-compatible deployment windows. Application rollback to the previous image is permitted only while the migrated schema remains compatible. Never roll back financial data with destructive down migrations. An irreversible migration requires reviewed maintenance/recovery steps and an explicit recovery point; restore is an incident procedure, not an automatic deployment undo. Preserve new postings and reconcile any recovery gap before reopening writes.

## Backup and disaster recovery

Back up PostgreSQL and private evidence outside the VPS, encrypted with independently recoverable keys. Define retention, access logs, integrity checks and alerting. Proposed baseline is daily encrypted backups with evidence manifest; suitability depends on the agreed RPO. If losing up to a day of records is unacceptable, introduce tested WAL archiving/PITR and more frequent evidence replication. Do not present daily backups as sufficient for an unknown financial RPO.

Restore into an isolated environment, validate database migration level, financial sums, allocations, audit continuity and evidence hashes/links, and verify login/permissions before traffic resumes. A filesystem copy of a live database volume is not the default backup strategy. Coordinate a backup snapshot or evidence manifest so approved evidence is recoverable with its database references. Document operator, restore commands, keys, timing, latest safe write point and reconciliation steps; schedule recurring drills and after material changes. Backups without measured restore evidence do not meet BRD acceptance.

## Monitoring and incident response

Monitor HTTPS/certificate expiry, app readiness, error rate, p95 response time, heap/GC, CPU/RAM, disk/inodes, PostgreSQL connections/locks/slow queries, pool saturation, migration status, background job age, quarantine backlog, reconciliation discrepancies and backup freshness. Central logs use structured redacted fields and correlation IDs, with protected access and retention. Financial audit remains distinct from operational logs.

BRD §1 mentions `log4j`. Confirm whether this explicitly requires Log4j2; proposed implementation, if confirmed, uses the Boot-compatible Log4j2 starter replacing the default provider, never multiple logging implementations. Log output does not monitor database health by itself. No logging dependency is installed now.

Incident runbook covers account compromise/session invalidation, exposed secrets, suspect duplicate postings, data isolation incidents, unavailable bank evidence, disk exhaustion and database recovery. Preserve financial/audit evidence; use an authorized maintenance mode to stop new money commands if integrity is uncertain. Correct through approved compensating workflows.

## Capacity and cost gates

The BRD's 2 vCPU/4 GB VPS and INR 1,000–2,000 monthly budget are planning targets, not a verified recommendation or price quote. Co-hosted PostgreSQL, scans, backups and exports compete for resources. Agree workload and recovery objectives, benchmark representative data and compare current provider costs/taxes/off-host storage before procurement. Scale vertically and optimize queries first; add read replicas/workers only with measured need and consistency design. Connection pooling is planned from the first deployment, rather than deferred until scale.
