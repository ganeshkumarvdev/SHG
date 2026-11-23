# System architecture

Latest V13 adds a reconciliation module for strict normalized loan-payment CSV staging, independent matching and unmatched/timing read projections. It consumes published approved-loan and ledger event contracts, retains source provenance and has no financial posting dependency. Original payments and their compensating reversals remain distinct historical events. [V13 API, security and certification limits](../../backend/BANK_RECONCILIATION.md).

Latest V12 implements evidence-backed dual-Admin full reversals. The reversals module orchestrates private supporting documents and independent decisions; ledger records exact immutable compensation and net projections/availability. Original source status and financial records remain retained; API effective status may be REVERSED. [Current workflow and remaining reconciliation boundaries](../../backend/PAYMENT_REVERSALS.md).

Latest V11: `approval` orchestrates independent Admin final decisions through published source/allocation/loan/proof/posting contracts. `ledger` owns official allocations, balanced receipt-control batches/entries and scoped schedule-unpaid projections. Database deferred constraints bind posting to APPROVED source status. No cross-module repositories are imported. [Current behavior, APIs and remaining financial work](../../backend/PAYMENT_POSTING.md).

V10 adds the allocations module for non-posting manual plan preview/preparation/history. It consumes published submissions, loan-approval, schedule and receipt-proof contracts; it does not import their repositories. Exact verified facts and approved manual bank snapshots are retained with audit/idempotency/scope and database consistency controls. [Current V10 behavior and financial gates](../../backend/ALLOCATION_PLANS.md).

Latest V9 slice: the loans module now owns immutable allocation-setting versions and Admin-side loan approval. Organization-level `LOAN_APPROVE` governs selection/approval, scoped visibility governs reads, and database constraints bind activation to an exact retained approval. Multiple independently approved loans per SHG are supported. MANUAL settings can activate; AUTOMATIC intent is retained but gated on confirmed calculations. Payment approval, allocations, balances and ledger remain pending. [V9 implementation contract](../../backend/LOAN_APPROVAL.md).

Latest V7 slice: non-posting payment submission and independent verification/return/rejection now extend intake and mandatory private receipt proof. Modules `submissions` and `verification` orchestrate published contracts without cycles; scoped queues and immutable request/decision/proof records have backend/database guards. DRAFT/ACTIVE loan captures can undergo this review without activation or balance effects. Actual loan activation and approval/ledger/allocation remain gated. [Current workflow](../../backend/PAYMENT_REVIEW.md), [validation](../../backend/VALIDATION.md). Earlier notes below describe previous increments.

Latest implemented slice (2026-11-21): repayment intake drafts and private revision-bound proof now extend the Java 17/Boot 4 backend through Flyway V6. The client requires screenshot/image/PDF/receipt evidence and names Admin/SHG Leader/Assistant as intended verifiers. Current implementation provides retained drafts/cancellation, scoped receipt capture, quarantine/scan integration, hash-checked downloads and mandatory proof readiness; it does not create submitted/verified/approved financial postings. Self-verification/final approval and bank activation/allocation remain unresolved. [Current contract](../../backend/REPAYMENT_INTAKE.md), [validation](../../backend/VALIDATION.md). Earlier implementation notes below describe prior increments.

Current implementation (2026-11-19): Java 17 / Boot 4.1.2 / JUnit 6 backend includes sessions/RBAC, geography/groups/members, banks/branches, scoped draft loans, immutable bank-term versions and captured bank schedules. V1–V4 are verified against PostgreSQL. Activation, payment/ledger/balance, reporting, closure, frontend and production deployment remain pending. Earlier proposal status statements below are historical.

[Current bank/loan contracts](../../backend/BANKS_AND_LOANS.md); [validation evidence](../../backend/VALIDATION.md).

Original proposal status: architecture design, 2026-11-11. Source: [complete BRD v1.1](../SHG_Management_System_BRD_v1.1.md), read through sections 1–24. Current stack decisions override conflicting BRD wording. Business proposals below require validation; the implemented subset is identified above.

## Repository and skill inspection

The repository initially contained only the BRD under `docs/`. No Maven project, application configuration, deployment files, or applicable AGENTS.md was found in the inspected project/ancestor locations. Preserve the BRD verbatim, including its recorded conflicts. Installed skill directories and plugin-cache SKILL.md inventories were inspected. No Spring Boot, Java, PostgreSQL, security, or backend architecture implementation skill was installed. Available frontend, document, Figma, and system utility skills do not govern this task. The earlier attempted Spring Boot marketplace registration failed; it is not an installed dependency. No skills or libraries were installed.

## Proposed topology

One Maven-built Java 17 Spring MVC application, organized by business domain, one PostgreSQL database, and one deployment unit. Spring Security enforces permissions and record scope. Spring Data JPA/Hibernate persist domain records; Flyway exclusively owns schema changes. Nginx serves the separately built Angular 20 application and proxies `/api`. Initial capacity is 500 registered users, not 500 simultaneous active sessions; concurrent workload is unknown.

```mermaid
flowchart LR
    B[Browser / Angular 20] -->|HTTPS same origin| N[Nginx]
    N -->|REST and session cookie| A[Spring Boot modular monolith]
    A --> P[(PostgreSQL)]
    A --> F[Private attachment volume]
    P --> O[Encrypted off-VPS backups]
    F --> O
```

Authentication and authorization are distinct modules. Payment submission, verification, approval, schedules, and ledger have distinct ownership but participate in one local financial transaction when approval changes official balances. No distributed transactions, microservices, message broker, or Kubernetes are justified initially.

## Version policy

| Component | Architecture baseline / constraint |
|---|---|
| Java | Exactly 17; compiler release and CI/runtime checks must enforce it |
| Spring Boot | Select 4.1.2, a stable release observed in official documentation on the inspection date |
| Framework / Security | 7.x, using the selected Boot BOM; no independent version overrides |
| JPA, Hibernate, PostgreSQL JDBC, Bean Validation, Flyway | Boot BOM-managed compatible versions, including PostgreSQL Flyway database support |
| OpenAPI / Swagger | springdoc 3.1.1 pinned at foundation initialization; the published matrix lists the 3.1.x family as Boot 4.1.x-compatible |
| PostgreSQL | PostgreSQL 17 major proposed; pin a supported patched image/digest after JDBC/Flyway integration validation |
| Maven | Maven 3.9.x wrapper proposal; pin an exact patch at initialization |
| Tests | JUnit 6 approved by the user on 2026-11-19 for unit and integration tests; use Boot-managed versions |
| Mockito / Testcontainers | Boot-managed versions subject to Java 17 smoke tests; do not mix JUnit major BOMs |

The exact Boot baseline does not authorize automatic future minor upgrades. Resolve and record the effective dependency tree, maintenance status, security advisories, Maven patch, database image digest, and Java 17 build/run smoke test at implementation time. No dependency compatibility has been execution-tested here.

Official references: [Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html), [managed dependencies](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html), [springdoc compatibility matrix](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot). These establish the baseline and version-management approach, not a completed project build.

## Domain and consistency boundaries

See [package ownership](BACKEND_PACKAGE_STRUCTURE.md), [database design](DATABASE_DESIGN.md), and [financial workflow](FINANCIAL_WORKFLOW.md). Business operations call module service contracts, never another module's repository or mutable entity. Reporting uses explicitly scoped projections; it cannot write domain tables. The approval orchestrator joins the participating module services in one database transaction. Durable notification rows are created in that transaction; delivery occurs after commit with retry and deduplication.

## Scope and operating assumptions

Initial scope follows BRD §3.1: groups, members, assignments, external bank loans, schedules, repayment workflow, follow-up, in-app notifications, closure, reports, audit, Tamil/English. Member login, savings, internal member loans, offline operation, mobile clients, SMS/WhatsApp, and automated statement import remain later features. Manual bank-evidence reconciliation is necessary for closure in the initial release. This reconciles BRD §3.2 with §14; it does not implement automated bank integration.

Proposed single organization deployment; multiple groups are data scopes, not separate tenants. Client must confirm organization boundaries before schema freeze. Typical 10–12 members per group is sizing information, not an enforced membership limit. UTC instants and Asia/Kolkata business dates are proposed; INR only initially.

## Risks and implementation gates

1. Boot 3 wording in BRD §24 is superseded by the explicit Boot 4 requirement.
2. The former JUnit 5 conflict is resolved: the user approved JUnit 6 on 2026-11-19. Validate the managed test stack on Java 17 during initialization.
3. Interest, allocation, grace periods, overpayments, cash collection, reversal and settlement rules must be confirmed before financial schema and endpoints are finalized.
4. Group scope must hold across detail, list, aggregate, export, attachment, and background-job paths.
5. A single VPS is a failure domain; off-host backup and demonstrated restore are release gates. Budget and performance targets are unverified.

## Documentation map

| Document | Purpose |
|---|---|
| [Package structure](BACKEND_PACKAGE_STRUCTURE.md) | Modules, contracts, coding standards |
| [Database design](DATABASE_DESIGN.md) | Proposed tables, constraints, indexes, migration policy |
| [Entity relationships](ENTITY_RELATIONSHIPS.md) | Cardinalities and aggregate boundaries |
| [RBAC](RBAC_DESIGN.md) | Permissions, scope, administration controls |
| [Financial workflow](FINANCIAL_WORKFLOW.md) | State transitions and posting integrity |
| [Security](SECURITY_DESIGN.md) | Session design, uploads, threats |
| [API specification](API_SPECIFICATION.md) | Proposed REST contracts and errors |
| [Testing](TESTING_STRATEGY.md) | Compatibility gate and acceptance evidence |
| [Deployment](DEPLOYMENT_ARCHITECTURE.md) | CI, VPS operations, backups |
| [Decisions](ARCHITECTURE_DECISIONS.md) | Conflicts, decisions, client questions, next phase |
