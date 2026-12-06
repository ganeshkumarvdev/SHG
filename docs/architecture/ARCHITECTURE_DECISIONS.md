V19 recovery decision: implement an explicit assisted operator handoff while verified contact channels are absent. Do not invent an email address, add an unconfigured delivery provider, persist plaintext tokens for retries, or expose a public account-enumeration/reset-request service. Recovery cannot activate accounts or bypass delegation/self-management restrictions. See [recovery contract](../../backend/ACCOUNT_RECOVERY.md).

V18 decision: formal closure combines current internal zero/unresolved/matching checks with independent bank-document attestations; a computed zero alone is insufficient. Pin the complete financial/reconciliation source, inherit verified proof at final approval, atomically close only the loan, and prohibit later financial/reconciliation writes or reopening. No unconfirmed settlement discounts, write-offs or interest rules are introduced. See [closure contract](../../backend/LOAN_CLOSURE.md).

V17 reporting decision: use reviewed, versioned PostgreSQL read projections and per-group permission intersections before aggregating or exporting. Display scheduled unpaid amounts as such, keep draft official balances null, and never label report output bank-certified. Bounded CSV exports are fresh read operations with mandatory audit; no new document/export library is introduced. See [report contract](../../backend/OPERATIONAL_REPORTS.md).

V16 decision: background in-app reminders require explicit retained per-loan/recipient/category enrolments, a current manager delegation and an opt-in worker. No implicit service-account entitlements or thread-local impersonation are created. A changed policy or manager authorization version requires re-enrolment; each poll rechecks current scoped authority and records a retained outcome. Reuse PostgreSQL authorization locking and existing cooldown history for replica-safe processing before introducing external job infrastructure. Escalation targets/hierarchy remain unconfirmed and are not invented. See [scheduled reminder contract](../../backend/SCHEDULED_REMINDERS.md).

# Architecture decisions and client validation register

## V13 — Normalized bank-payment staging and independent matching (2026-11-23)

Implement [payment-only reconciliation](../../backend/BANK_RECONCILIATION.md) through a versioned UTF-8 CSV contract instead of guessing native bank debit/credit semantics. Retain source bytes/hash, immutable canonical identities and overlap occurrences. Reject conflicting facts; require an independent authorized matcher, exact same-loan/kind/amount/currency and one active event association. Preserve unlinks/relinks and historical original/reversal cash-flow events. Do not adjust ledger balances or infer bank principal/closure from matched payments. Full bank-balance review requires actual bank balances/documents and future signoff; this increment reports payment coverage/timing only.

## V12 — Evidence-backed dual-Admin full reversal (2026-11-23)

Implement [exact compensating reversal](../../backend/PAYMENT_REVERSALS.md), preserving the original approved event and exposing effective REVERSED state. Separate reversal capability from approval, require both at organization scope, require different requester/decider and clean supporting documents. Reuse private blob/scanner behavior through an attachment contract; scan outside transactions and reauthorize afterward. Full original receipt/allocations only; no arbitrary partial amounts. Net projections and future posting caps exclude compensated allocations. Block settled/closed loans until a reopening design exists. Actual bank import/matching remains the next increment and needs a concrete lender format or agreed schema.

## V11 — Independent Admin final review and receipt-control posting (2026-11-23)

Implement [final decisions and posting](../../backend/PAYMENT_POSTING.md) with organization-only approval authority and scoped data visibility, excluding all facts/allocation contributors and current verifier. Exact source plan, official allocations, a balanced internal receipt/application/unapplied ledger, APPROVED status, audit and idempotency must commit together. Do not invent lender GL accounts or interest/principal splits. Schedule-minus-posted-allocation projections explicitly remain unreconciled and are not outstanding principal. Negative decisions enable audited correction/rejection without posting. No approved rows are mutable; reversals, reconciliation, unapplied disposition and cross-claim duplicate tooling are later increments.

## V10 — Non-posting manual allocation preparation (2026-11-23)

Implement [immutable plans and previews](../../backend/ALLOCATION_PLANS.md) before financial posting. Scope is explicit REPAYMENT_ALLOCATE plus view. Use only current VERIFIED facts, clean pinned proof and active Admin-approved MANUAL loan snapshots. Allow exact partial and unapplied proposals, explicit advance intent and retained bank-reference provenance. Preserve schedule totals as original facts rather than claim they are current remaining balances. No component formula, automatic policy activation, installment reservation or paid status is introduced. Future final Admin approval must exclude every retained facts/allocation contributor and the verifier, lock/recheck official available amounts and post atomically; V10 is not that approval.

## Repayment policy selection and Admin-only final approval (2026-11-23)

The client explicitly restricted final payment approval to Admin and delegated suitable policy choices. Adopt [the bank-backed repayment policy](BANK_REPAYMENT_POLICY.md): lender-authoritative component rules; oldest-due-first suggestions when lender-compatible; partial amounts with remaining dues; excess retained unapplied pending bank confirmation; explicit bank-backed advance/prepayment treatment; separate verifier/final Admin approver; linked, dual-controlled reversals. These are selected application policies, not a universal RBI appropriation order. Actual bank terms and regulatory applicability must be sourced per loan. This document change does not implement payment allocations, final approval, ledger or automatic activation; V9 remains unchanged. Earlier unresolved separation-of-duties notes are superseded by the selected policy.

## V9 — Admin loan approval and allocation intent (2026-11-22)

Implemented [versioned settings and Admin loan approval](../../backend/LOAN_APPROVAL.md) without introducing payment posting. `LOAN_APPROVE` requires organization authority, independent of role names. An omitted registration mode produces an unconfigured draft for compatibility; approval cannot infer a default. MANUAL activation pins current effective bank source snapshots and latest settings. AUTOMATIC selection records intent but returns a clear conflict on activation until bank rules are confirmed. Multiple loans per group are supported with separate approvals. Approved context remains frozen pending a future rescheduling/policy-change workflow. Historical ACTIVE loans are not retroactively declared approved. Loan registrar self-approval is permitted with Admin authority; payment contributor self-review remains prohibited. Final verifier/approver separation is still unresolved.

Latest continuation (2026-11-21, V7): implement non-posting submission with pinned clean proof and independent verification/return/rejection. This uses a no-self-review security baseline; approval to continue is not approval of bank calculation/allocation or posting rules. Captured DRAFT/ACTIVE loans can undergo non-posting claim review without activation or balance effect. Positive verification requires current bank context/intact proof; a negative return/rejection can resolve stale context. Returned intake needs a new retained revision and new revision-bound proof before resubmission. Final approval/ledger remains gated. [Exact workflow contract](../../backend/PAYMENT_REVIEW.md).

Status: proposed architecture baseline, 2026-11-11. The current task fixes the technology stack; unresolved business policy remains unresolved. This record does not amend the source BRD.

Implementation update (2026-11-19): Java 17 / Boot 4.1.2 / approved JUnit 6 foundation now includes V1/V2 identity/security schema, local bootstrap, JSON cookie sessions with CSRF/revocation, guarded user/role/scope administration and audit. The latest Maven clean verification passes 44 tests including real PostgreSQL scenarios. Initial administration is deliberately organization-scoped and bounded by the operator's own organization permissions; bootstrap defaults to USER_MANAGE/ROLE_MANAGE/GROUP_ASSIGN and allows additional rights only through explicit local operator selection. These implementation defaults require client/security review before production; they do not settle financial authority, dual control, reset delivery or other unresolved client questions. Current operational contracts: [AUTHENTICATION.md](../../backend/AUTHENTICATION.md).

Latest operational increment adds geography, groups, persons, memberships, scoped staff projection and conditional contact APIs; V1–V3 and 63 tests pass. Decisions: no login is auto-created for a member; no universal mobile uniqueness or 10–12 member cap; exact geography parent levels remain flexible while cycles are prohibited; formal group closure stays gated; simultaneous cross-group enrollment defaults to UNCONFIRMED pending client response. GEO/PII permissions are explicit new catalogue capabilities, never automatically assigned. [Domain contracts and remaining policy choices](../../backend/GROUPS_AND_MEMBERS.md).

## Decisions

| ID | Decision / status | Rationale and consequence |
|---|---|---|
| ADR-01 | Modular monolith, selected | One Java 17/Boot 4 application and PostgreSQL transaction boundary suit initial scale; package ownership supports later growth |
| ADR-02 | Java 17 + Boot 4.1.2 baseline, selected | Exact stable baseline from inspected official documentation; Framework/Security 7 and persistence dependencies follow Boot BOM; runtime proof still required |
| ADR-03 | JUnit 6, approved 2026-11-19 | User explicitly approved JUnit 6 for unit and integration tests; Java 17 and Boot 4 remain fixed; use Boot-managed dependencies |
| ADR-04 | Session cookie + CSRF, recommended | Same-origin Angular/Nginx enables straightforward revocation and avoids bearer-token storage; restart logout initially accepted only as a proposal |
| ADR-05 | Dynamic role permissions with role-bound scope, selected | Prevent cross-group access and cross-role scope escalation; admin is configurable, not omnipotent by name |
| ADR-06 | Loan-first financial locking, recommended | Serializes competing approvals, amendments, reversals and closure; transactions and unique constraints guarantee one original posting |
| ADR-07 | Immutable approved history, selected | Reversals compensate, corrections retain revisions; no silent financial update/delete |
| ADR-08 | Bank schedules as input, selected | No invented interest or allocation algorithms; automated generation awaits confirmed terms |
| ADR-09 | Manual evidence reconciliation initially, recommended | Closure requires reconciliation; automated bank statement import remains later BRD scope |
| ADR-10 | PostgreSQL normalized model and Flyway, selected | Relational integrity, role/assignment history and auditable schema evolution; Hibernate validate only |
| ADR-11 | Private evidence volume, recommended | Operational simplicity on VPS; typed links, quarantine and backups required; object storage later |
| ADR-12 | Durable notification jobs within DB, recommended | Approval atomically creates notification intent; retry after commit avoids loss/duplicate delivery without broker |
| ADR-13 | Repayment subledger, selected scope | Records approved bank repayments and reversals; does not invent full general accounting or savings cashbook |
| ADR-14 | INR and Asia/Kolkata business dates, proposed | Matches BRD currency/context; UTC event instants; client must approve date/cutoff policy |
| ADR-15 | No new application/build files, completed task boundary | This stage delivers 11 Markdown documents only; no controllers, services, entities, repositories, migrations or frontend |

## Conflicts and gaps in the BRD

| Source | Issue | Resolution / action |
|---|---|---|
| §1 versus §24 | Boot 4.x versus Boot 3.x | Explicit current instruction and §1 prevail: Boot 4; preserve source BRD and request owner correction |
| Original fixed testing stack | JUnit 5 versus Framework 7 integration requirement | Resolved 2026-11-19: user approved JUnit 6; no Java/Boot change |
| §3.2 versus §14 | Reconciliation later, yet closure requires it | Propose manual statement/evidence review initially; automatic import later |
| §11.1 versus §11.4 | Initial SUBMITTED versus DRAFT lifecycle | Direct submit supported; draft UI/storage optional; neither changes balances |
| §§7.1/7.3 | Group status lists differ | Propose Draft/Active/Inactive/Closure Pending/Closed, final transitions require client agreement |
| §§9/12 | Overdue listed as loan status | Store lifecycle separately from computed overdue indicator; no competing balance/status truth |
| §§6/7 | District/Block/Village versus State/Panchayat fields | Flexible geography tree, allowed levels/parentage must be confirmed |
| §19.4 | Pooling mentioned as future scaling | Use bounded connection pooling from first deployment |
| §1 | Monitoring mentions log4j ambiguously | Confirm Log4j2 requirement; no mixed logging providers or claim logs replace monitoring |
| §21 phase 3 | Installment generation listed without formulas | Bank schedule entry first; generation blocked until bank-approved rules |

## Important assumptions, not confirmed business rules

- Single organization with multiple SHG groups; no multi-tenant organization isolation claimed.
- Registered users up to 500; concurrent sessions/throughput unknown. Typical group size is not a validation cap.
- Member registration does not create a login. Member login/savings/internal loans/offline/SMS/WhatsApp are deferred under BRD §3.2 unless scope changes.
- Multiple historical loans and membership/assignment periods are retained; simultaneous active loans, multiple leaders and cross-group membership constraints await confirmation.
- Self-approval is prohibited. Stronger submitter/verifier/approver independence is proposed and not an assumed client staffing arrangement.
- Financial officiality begins at authorized approval; the system is monitoring external bank records, not executing bank transfers. Field cash collection, if required, adds custody/accounting requirements.
- Initial full reversal, no unapplied overpayment posting and no closed-loan mutation are conservative proposed gates, not invented bank repayment rules.

## Client question register

| ID | Question | Owner / blocks |
|---|---|---|
| Q01 | Confirm CO/CRP meanings, exact Assistant duties and staff escalation chain | Client operations; role templates |
| Q02 | Which roles may submit, verify, return, reject, approve, reverse and reconcile? Must all three actors differ? | Finance/security; financial permissions and workflow activation |
| Q03 | Can a group have multiple leaders, and must leaders be active members? How are vacancies handled? | Client; assignment constraints |
| Q04 | Can members belong to multiple groups concurrently? Which identifiers identify duplicate people? | Client; membership/identity constraints |
| Q05 | Are member login, savings, internal loans, offline, SMS/WhatsApp required now? | Product; release scope |
| Q06 | Confirm State/Panchayat hierarchy, organization boundaries and descendant-area visibility | Client/security; geography, isolation, tenancy |
| Q07 | Provide bank schedules/terms and allocation priority, component split, rounding, day-count, penalties, grace and rescheduling rules | Bank/finance; financial schema/calculation activation |
| Q08 | Are partial, advance and excess payments allowed? How are credits, refunds and settlement differences treated? | Bank/finance; allocation/reversal model |
| Q09 | Can a group have multiple active loans, or staged disbursements? Are sanctioned/disbursed constraints always valid? | Bank/client; loan activation/schema |
| Q10 | Direct-to-bank payment or cash collected by staff? Required receipts, custody, deposit and discrepancy process? | Client finance; cashbook boundary and proof controls |
| Q11 | Which proof is mandatory by payment mode, who checks it, and what is the external-reference uniqueness namespace? | Bank/finance; duplicates/evidence |
| Q12 | Are full/partial reversals allowed, who independently authorizes them, and are there closed-period/closed-loan restrictions? | Finance; reversal final schema |
| Q13 | What bank statement/closure proof establishes reconciliation and closure? How are discrepancies resolved and loans reopened? | Bank/client; closure implementation |
| Q14 | Can group closure occur with outstanding loans/other obligations? What prevents later entries? | Client; group lifecycle |
| Q15 | Exact reports, PDF/XLSX/CSV layouts, Tamil fonts, reporting date basis and field-level privacy? | Client/report consumers; exports |
| Q16 | Reminder frequency, quiet hours, escalation, timezone, cutoff and holidays? | Operations; reminders/overdue |
| Q17 | Privacy purpose, consent/other basis, retention, access, export and incident policies? | Client/privacy owner; production release |
| Q18 | Login identifier, password reset delivery/identity verification, MFA, session expiry and administrator recovery policy? | Client/security; authentication release |
| Q19 | Required concurrency, data volumes, p95 latency, uptime, RPO/RTO, backup retention, support owner and budget? | Operations/client; deployment sizing and release |
| Q20 — resolved | Use JUnit 6 for unit and integration tests? | Approved by user on 2026-11-19; Java 17 and Boot 4 reaffirmed |
| Q21 | Does log4j mean Log4j2 is mandatory, and where must logs/alerts be retained? | Technical/operations owner; logging setup |
| Q22 | Idempotency retry/retention window, bank-reference normalization, sensitive grant delegation and dual control policy? | Finance/security; duplicate and privilege controls |

Questions Q01–Q19 carry forward all BRD §23 topics and add operational precision. Q20–Q22 arise from technology compatibility and integrity/security design. Missing answers block dependent implementation, not unrelated documentation.

## Major risks and responses

| Risk | Response / remaining dependency |
|---|---|
| Wrong bank balance from guessed formulas | No automatic formula/allocation; bank-approved fixtures and evidence |
| Duplicate/concurrent postings | Durable idempotency, unique posting keys, stable loan locks and real database race tests |
| Unauthorized group access | Role-bound scope at every query/command/export/evidence path; current authorization on replay |
| Privilege escalation/self-approval | Delegation ceilings, immutable actor history and separate financial permission checks |
| Approval evidence overwritten or deleted | Version/hash pinning, typed links, private storage, retention controls |
| Discrepancy hidden by cached balance | Rebuildable projections, ledger/allocation reconciliation and separate bank observations |
| VPS failure / backup unusable | Off-host encrypted DB/evidence backups and measured restore drills; RPO/RTO outstanding |
| Dependency/runtime mismatch | JUnit 6 decision approved; Java 17 smoke build and effective dependency evidence still required |

## Next implementation phase

1. Validate remaining client questions, especially Q02/Q06–Q13/Q17–Q19, and record signed-off policy outcomes. Q20 is resolved by the user's JUnit 6 approval. Correct BRD §24 through its owner.
2. Initialize with Java 17, Boot 4 and approved JUnit 6. Validate managed dependencies, springdoc and PostgreSQL/Flyway support; pin wrapper, plugins and images. Do not change Java/Boot to bypass environment issues.
3. Initialize Maven source layout and minimal environment configuration. Implement authentication, account lifecycle, dynamic roles and role-bound scope, audit/error/localization foundation, plus their Flyway migrations and isolation tests.
4. Deliver geography/group/member/assignment vertical slice with adversarial cross-group tests before bank/financial APIs.
5. Only after bank policies are approved, implement loan/schedule registration, then submission → verification → approval/ledger → reversal/reconciliation/closure with transaction and race tests.
6. Complete reports/reminders, operational CI/CD, hardening, load tests and database/evidence restore acceptance before production.

This proposal was presented in the conversation before documentation creation. No new approval is required merely to read/review these documents; implementation is a subsequent task.

## Implemented financial capture decisions — 2026-11-19

V4 adds banks/branches, scoped draft loans, retained bank terms and captured bank-issued schedules. This advances capture independently of unconfirmed calculation/approval rules. Full contracts and technical limits are in [BANKS_AND_LOANS.md](../../backend/BANKS_AND_LOANS.md). Earlier next-phase statements above record the original proposal; this section describes the current implementation.

- Editable bank references use JPA; append-only financial snapshots use explicit JDBC under the same service-level transaction manager. No mutable entity crosses modules and no extra persistence library is required.
- All money is exact decimal-string `BigDecimal` / `NUMERIC(19,2)`; input overprecision is rejected. Rates are bank metadata only. Unknown component breakdowns remain null; a supplied complete breakdown must sum exactly to its total.
- Terms/schedules are immutable from first capture, with database UPDATE/DELETE/TRUNCATE rejection and same-loan composite foreign keys. A correction creates another revision. Registration must commit with initial terms. Effective-as-of-today terms are separate from latest captured terms; schedule latest pointer indicates capture only.
- Loan registration/term/schedule commands require durable actor/operation/resource retry keys, current authorization before replay and transactional audit/idempotency. Amendments lock the draft loan and check expected version. The existing global policy lock serializes writes conservatively; future throughput requires measurement and reviewed lock refinement.
- New BANK_MANAGE/LOAN_SCHEDULE_MANAGE/LOAN_ACCOUNT_VIEW capabilities receive no grants automatically. Full account references are independently scoped and excluded from operational audit/replay payloads. Bank master writes need organization scope.
- A group-local internal registration reference is unique. Real bank-account duplicate normalization, multiple active loans, rate/allocation rules, verified evidence and approval separation remain unresolved. Only drafts/captures are exposed; no official balances, activation, repayments, ledger or closure are implemented. Source reference text is not verified evidence.

## Implemented local runtime decisions — 2026-11-21

The next independent increment is CI/container verification while bank activation/allocation/approval decisions remain unanswered. Java 17, Boot 4 and JUnit 6 remain fixed. The Docker image packages the already-tested JAR, uses a pinned Java 17 JRE and numeric non-root identity, and adds no application dependency. Compose uses isolated private networks, a localhost-only HTTPS proxy, per-service secret files, separate schema migration/runtime database logins and DB-dependent loopback readiness. The exact trusted Nginx IP is outside dynamic allocations; changing its subnet/address requires matching application trust configuration and a repeat smoke test. No financial behavior was added or inferred. GitHub Actions has read-only permissions, immutable action pins and no deployment/publish step. [Current runbook and outstanding release gates](../../ops/README.md).

## Confirmed repayment proof and implemented intake — 2026-11-21

Client confirmation: screenshot/image/PDF/receipt proof is mandatory; Admin/SHG Leader/Assistant are intended verifiers under dynamic permission and group scope. This does not settle authenticity criteria, self-verification, final approval or allocation policy. V5/V6 add preliminary drafts and private immutable proof/scan records, with author-only mutations and explicit REPAYMENT_VIEW for scoped reading. Evidence is pinned to facts revisions, quarantined by default and downloaded only after scan clearance plus hash verification. Scanning holds no database locks and reauthorizes before recording a result. No Java/Maven dependency was added; the optional ClamAV service is an external security check, not a business verifier. Real-engine acceptance, content-disarm/retention/quotas/restore controls remain release work. [Exact contract](../../backend/REPAYMENT_INTAKE.md).

## Verification sources (original architecture proposal)

Sources checked on 2026-11-11; rolling documentation can change, so record an effective dependency tree at initialization.

- [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html) and [managed dependency coordinates](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html): chosen Java/Boot baseline and BOM approach.
- [Framework 7 TestContext support](https://docs.spring.io/spring-framework/reference/testing/testcontext-framework/support-classes.html): JUnit integration gate.
- [springdoc matrix](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot): Boot 4.1/springdoc compatibility family.
- [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html) and [password storage](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html): SPA session protections and adaptive hashes.
- [PostgreSQL 17 numeric types](https://www.postgresql.org/docs/17/datatype-numeric.html) and [explicit locks](https://www.postgresql.org/docs/17/explicit-locking.html): exact decimal storage and database locking mechanisms. The particular schema/locking protocol is this project's proposal and must be tested.
