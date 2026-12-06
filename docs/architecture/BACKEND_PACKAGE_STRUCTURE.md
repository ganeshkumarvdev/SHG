V19 keeps credential writes and recovery DTO/service/repository code in users; authentication owns independently committed purpose-scoped recovery throttling. Existing security/session and audit boundaries are reused without adding delivery infrastructure. See [recovery contract](../../backend/ACCOUNT_RECOVERY.md).

V18 adds org.shg.closure API/service/repository boundaries with shared private-file/scanner infrastructure and a scalar loan module contract. Financial eligibility/fingerprints are versioned database projections; no interest, waiver or allocation policy is added. See [closure contract](../../backend/LOAN_CLOSURE.md).

V17 adds org.shg.reports API, service, repository and CSV domain packages plus authorization-owned report capability gating. Reports deliberately consume versioned cross-domain read projections; writes remain in source modules. See [report contract](../../backend/OPERATIONAL_REPORTS.md).

V16 adds notification scheduling services/repository/API, authorization-owned delegation revalidation and a submissions-owned payment reminder projection that reuses existing verification/final-approval independence contracts. See [scheduled reminder contract](../../backend/SCHEDULED_REMINDERS.md).

V15 adds `org.shg.notifications` with API, domain timing, transactional service and JDBC repository packages. Ledger and role contracts provide outstanding-installment candidates and eligible-recipient checks. See [notification contract](../../backend/NOTIFICATIONS.md).

Current implementation addition: `org.shg.followups` contains API DTOs/controllers, transactional services and JDBC repositories; loan and role module contracts resolve loan scope and eligible staff. See [follow-up contract](../../backend/FOLLOWUPS.md).

# Backend package structure

V13 adds `reconciliation.api/domain/service/repository`: bounded standard-library CSV parsing, retained imports/occurrences, independent match/unlink commands and period read models. Published `LoanReconciliationDirectory` authorizes approved loan context; `LedgerReconciliationDirectory` exposes original/compensating events and candidates. Reconciliation imports no other module's repository and never calls financial posting. [Exact V13 contract](../../backend/BANK_RECONCILIATION.md).

V12 adds `reversals.api/service/repository` for request/decision/evidence lifecycle. It uses `ledger.contract.PaymentReversalDirectory` for source locking/exact compensation and `attachments.contract.PrivateEvidenceFiles` for validated immutable blob/scanner operations. Ledger owns counter-batches, counter-entries and allocation compensations; reversals owns retained requests, supporting evidence and decisions. No cross-module repository imports or service dependency cycle is introduced. [V12 contract](../../backend/PAYMENT_REVERSALS.md).

V11 adds `approval.api/service/repository` for final Admin decisions and `ledger.api/service/repository/contract` for official allocations, receipt-control posting and projections. Published `SubmissionApprovalDirectory`, `AllocationApprovalDirectory`, `LoanFinancialDirectory` and `PaymentPostingDirectory` maintain boundaries. Approval consumes existing proof and approved-loan contracts; submissions retain verification while projecting final status. This adds no reverse service dependency from ledger/allocations into approval. [V11 runtime contract](../../backend/PAYMENT_POSTING.md).

V10 adds `allocations.api` (validated plan/preview DTOs and routes), `allocations.service` (transactional orchestration), and `allocations.repository` (immutable plan/history SQL). Published `submissions.contract.SubmissionAllocationDirectory`, `loans.contract.LoanAllocationDirectory` and `schedules.contract.ScheduleAllocationDirectory` expose source eligibility, approved pins and original schedule facts. Allocations also uses existing proof/audit/idempotency contracts; no JPA entity is exposed and no cross-module repository import is introduced. [V10 runtime contract](../../backend/ALLOCATION_PLANS.md).

V7 modules: `submissions` owns immutable requests and receipt pins, scoped read projections and author submission orchestration. `verification` owns immutable human review decisions, calling `submissions.contract.SubmissionReviewDirectory` and `attachments.contract.PaymentProofDirectory`. Submissions depend on repayment/loan/attachment contracts; intake and attachments never call verification. This preserves an acyclic modular monolith. Every command uses service transactions, server-derived identity and safe DTOs. [Current API and invariants](../../backend/PAYMENT_REVIEW.md).

Latest implemented modules (2026-11-21): `repayments` owns preliminary intake drafts/revisions/cancellation and publishes `RepaymentEvidenceDirectory` for safe author/read/locked-upload access. `attachments` owns private evidence blobs, immutable metadata/scan records, bounded validation, scoped downloads and an out-of-transaction scanner orchestrator. It depends on the repayment contract; repayments do not depend on attachments. Repayments obtain scalar bank context through `loans.contract.RepaymentLoanDirectory`. Services retain transaction boundaries; no mutable entity crosses modules. These modules add no Java/Maven dependency and implement no official verification/approval/ledger behavior. [Exact contracts](../../backend/REPAYMENT_INTAKE.md).

Status: proposed, documentation only. Source: BRD §§3–18 and the current task. A single Maven application is sufficient initially; package modules are logical boundaries, not separate deployables. `org.shg` is a placeholder pending confirmation of the organization's owned reverse-domain name.

```text
org.shg
  bootstrap
  authentication
  authorization
  users
  roles
  geography
  groups
  members
  banking
  loans
  schedules
  repayments
  verification
  approval
  ledger
  followup
  notifications
  closure
  reports
  audit
  attachments
  shared
```

| Module | Owns | Published business contract / dependency |
|---|---|---|
| authentication | Login, logout, reset tokens, session lifecycle | Uses users credential/status contract; never returns hashes |
| authorization | Access decisions, effective-dated scope grants, policy evaluation | Reads roles, users, geography, group/member identity projections |
| users | Accounts, activation, language preference, member-account link | Account/status lookup and administration |
| roles | Roles, permission catalogue, role-permission mappings, user-role assignments | Effective permission lookup; guarded administration |
| geography | Unit hierarchy and ancestry | Validated ancestry lookup; no user grants |
| groups | SHG identity, lifecycle | Group identity/state lookup; staff scope belongs to authorization |
| members | Person profiles and dated group memberships | Personal/limited member projections; account optional |
| banking | Banks and branches | Branch validation and bank metadata |
| loans | Registered bank loans, retained term revisions | Loan locking, terms, activation; references group and branch IDs |
| schedules | Versioned bank schedules, installments | Validate and apply allocations against a schedule version |
| repayments | Submission identities, immutable submitted revisions, correction lineage | Submit and retrieve current revision/state |
| verification | Verification, rejection and return history | Verify a specific submitted revision |
| approval | Approval decisions, reversal orchestration, financial idempotency | Coordinates repayments, loans, schedules, ledger, audit, notifications |
| ledger | Immutable approved repayment postings and compensations | Posting/reconciliation projections; no arbitrary balance setter |
| followup | Visits, contacts, outcomes, next action | Scoped activity commands and queries |
| notifications | In-app inbox, preferences, reminder rules, durable delivery work | Transactional enqueue and idempotent processing |
| closure | Evidence, review, closure decisions | Coordinates loan lock, repayment checks and reconciliation |
| reports | Dashboard, query projections and controlled exports | Read-only scoped queries, no domain state mutation |
| audit | Append-only actor/action snapshots | Transactional append; separate read permission |
| attachments | Private storage metadata, quarantine, authorized retrieval | Evidence reference validation, no public storage URLs |
| bootstrap | Application entry point and environment wiring | Configuration only; no business decisions |
| shared | Error envelope, clock, correlation ID, basic value types | Must not become a general service/repository dumping ground |

Within a business module use `api` (controllers and request/response DTOs), `service` (use cases and transaction boundaries), `domain` (entities, value types and state rules), and `repository` (JPA persistence). Add a small `contract` package only for an actual cross-module service/projection. Do not create empty layers, generic base services, repositories per DTO, or interfaces with a single implementation without a concrete need.

## Allowed dependencies

Controllers call their use-case services. Cross-module use cases reference contracts and scalar IDs, not repositories or mutable entities. Financial orchestration belongs to approval; ledger and schedules do not call approval. Notifications/audit are downstream append contracts and must not call financial mutation services. Avoid cyclic service dependencies. Database foreign keys across modules remain necessary for integrity; logical encapsulation does not remove relational constraints.

Reporting may use explicit SQL/JPA projections spanning tables under reviewed ownership contracts. Every such query starts with the same backend authorization predicate; it is not a repository bypass for unscoped access. Do not add Spring Modulith or an architecture framework simply to enforce package conventions initially.

## Coding standards

- Constructor injection; no field injection. Immutable request/response DTOs where useful, including Java 17 records. Jakarta persistence and validation namespaces.
- DTOs at HTTP boundaries; entities never serialized. Explicit writable fields prevent mass assignment of actor, group scope, status, approval or balance.
- Service-level transactions; orchestration and participants share the same transaction. Avoid self-invocation pitfalls and `REQUIRES_NEW` for financial audit/posting.
- Small focused services, explicit state transitions, named permission checks, no business calculations in controllers or repositories.
- Bean Validation for shape/ranges; service checks for cross-record rules; database constraints for final integrity.
- Centralized exception mapping to stable problem codes, correlation IDs and field errors. No SQL/stack trace disclosure.
- Explicit fetch plans, bounded pagination, read projections, `open-in-view=false`, optimistic versions for editable records; locks for serialized financial decisions.
- Monetary `BigDecimal` from decimal strings, never double; explicit scale and approved rounding policy. No invented interest strategy.
- UTC `Instant` for events; `LocalDate` for bank dates; injected clock for deterministic tests. English permission codes and stable error codes, localized Tamil/English messages.
- Tests mirror business risks and module contracts, rather than getters or framework internals. See [testing strategy](TESTING_STRATEGY.md).

The initial architecture task created documentation only. Subsequent source now lives under `backend/`, implementing accounts/authentication/authorization, geography, groups, members, dated memberships, banks/branches, draft loans and captured schedules. JPA repositories own editable master records; financial snapshot repositories use parameterized JDBC for insert-only versions, sharing service transactions with audit and idempotency. Scoped SQL projections and published scalar/DTO contracts enforce record/field isolation. `schedules` depends on `loans.contract.LoanCaptureDirectory`; `loans` depends on group/bank contracts, without a reverse schedule dependency. Approval/ledger/closure remain planned. See [group/member APIs](../../backend/GROUPS_AND_MEMBERS.md) and [bank/loan APIs](../../backend/BANKS_AND_LOANS.md).
