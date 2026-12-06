V19 adds immutable hash-only password reset grants and one-time redemption/revocation endings, current account/version bindings and deferred credential-rotation completeness. No plaintext bearer secret is stored. See [recovery contract](../../backend/ACCOUNT_RECOVERY.md).

V18 adds retained closure requests, verification/proof pins, decisions and evidence/scans. Central blockers/fingerprints and immediate/deferred constraints enforce settled known obligations, independent participants, mandatory clean proof and atomic CLOSED status. Closed-loan repayment/reconciliation writes are sealed. See [closure contract](../../backend/LOAN_CLOSURE.md).

V17 adds three read-only reporting views for loan facts, net approved installment balances and retained payment-submission status. It changes no financial records. Runtime receives SELECT only on reviewed views. See [operational report contract](../../backend/OPERATIONAL_REPORTS.md).

V16 preserves V15 notices while adding source-kind/same-loan constraints for payment notices, immutable reminder enrolment revisions and append-only worker outcomes. See [scheduled reminder contract](../../backend/SCHEDULED_REMINDERS.md).

V15 adds append-only loan reminder policy revisions, reminder run history, recipient-owned in-app delivery snapshots and read acknowledgements. Composite foreign keys bind loan/recipient/instalment identity. See [notification contract](../../backend/NOTIFICATIONS.md).

Current implementation addition: V14 adds immutable loan_followups revisions, loan-derived group identity, assigned staff references, contact/next-contact dates and non-posting no-payment observations. See [follow-up contract](../../backend/FOLLOWUPS.md).

# PostgreSQL database design

V13 adds immutable bank import bytes/hash/metadata, canonical transaction facts, every import occurrence, match revisions and unlink events. Unique loan/transaction IDs and file hashes, exact loan/kind/amount/currency FKs, creation-transaction windows and deferred completeness checks preserve provenance. Locked independent match guards enforce one active bank-row/event association while retaining withdrawn history. New read views receive SELECT-only runtime grants. No ledger/approval/allocation rows are mutated. [V13 schema contract](../../backend/BANK_RECONCILIATION.md).

V12 adds immutable reversal requests, decisions, evidence/scans/pins and compensating ledger/allocation records. Unique original-batch/entry/allocation links, same-loan amount FKs, independent authority/evidence guards, insertion windows and deferred exact/balanced reconciliation protect reversal. `effective_repayment_allocations` excludes exactly compensated originals; both future posting caps and projections use it. Original source status/financial records remain unchanged. [Exact V12 schema behavior](../../backend/PAYMENT_REVERSALS.md).

V11 adds immutable final decisions, official repayment allocations and receipt-control ledger batches/entries. Composite source/plan/loan FKs, source uniqueness, cumulative installment locking/limits, transaction-only insertion windows, account/side constraints and deferred exact/balanced posting checks protect financial consistency. Final decision and parent workflow must agree at commit; APPROVED is terminal. Negative decisions cannot post. No existing migration is rewritten. [Exact V11 invariants](../../backend/PAYMENT_POSTING.md).

V10 adds append-only allocation-plan headers and lines, with same-source/loan/schedule composite FKs, unique revision/selection keys, positive verification pins, approved MANUAL source window, deferred amount/ceiling/advance checks and creation-transaction-only line insertion. Amounts remain NUMERIC(19,2); no ledger or official allocation table exists yet. [Exact V10 database and transaction contract](../../backend/ALLOCATION_PLANS.md).

V9 adds append-only `loan_allocation_settings` (unique loan/revision, MANUAL or AUTOMATIC, selector/time/reason) and `loan_approvals` (one per loan, exact terms/schedule/setting IDs, expected loan version, approver/time/date/reason). Composite foreign keys prevent cross-loan references. Insert guards require organization authority and current effective consistent source snapshots; deferred triggers require approval and activation to commit together. Approved context is frozen and historical settings/approvals cannot be updated, deleted or truncated. Multiple ACTIVE loans in the same group are allowed. Existing loans receive no inferred allocation mode or approval. [V9 contract and legacy boundaries](../../backend/LOAN_APPROVAL.md).

V7 adds immutable `repayment_submissions`, exact revision/hash-bound `repayment_submission_evidence`, and immutable `payment_verifications`. Unique draft/revision requests and unique decisions prevent duplicate transitions. Deferred constraints enforce mandatory proof, original authorship and parent/request/decision consistency; insert guards require matching clean scans and freeze proof selection after submission. Self-review is blocked in PostgreSQL as well as services. Draft status is widened to VARCHAR(30) and gains controlled review states. No ledger/allocation/approval table is introduced. [Exact V7 contracts](../../backend/PAYMENT_REVIEW.md).

Latest intake/evidence subset (2026-11-21): V5 adds repayment draft headers, immutable revisions/cancellations and explicit REPAYMENT_VIEW. Same-loan version FKs and deferred initial-revision checks preserve identity/history. V6 adds private receipt files pinned to exact draft revisions and immutable SHA-bound scan results. File/scan records reject UPDATE/DELETE/TRUNCATE. Mandatory clean-proof upload readiness is separate from human verification/posting. [Exact runtime contract](../../backend/REPAYMENT_INTAKE.md); wider submission/approval/allocation/ledger entities below remain planned.

V4 implementation (2026-11-19): banks, bank_branches, draft shg_loans, loan_term_versions, loan_schedule_versions, loan_schedules and idempotency_records are now implemented. NUMERIC(19,2) stores exact money; NUMERIC(12,8) stores optional rate metadata without calculation. Snapshot tables reject UPDATE/DELETE/TRUNCATE. Composite same-loan foreign keys protect snapshot ownership and latest pointers; a deferred constraint requires initial terms at commit. Group-local registration references and revision/installment numbers are unique. Financial payment/ledger/closure and verified attachment entities below remain proposals.

[Current bank/loan contracts](../../backend/BANKS_AND_LOANS.md); [validation evidence](../../backend/VALIDATION.md).

Status: normalized logical proposal, not executable DDL. Source: BRD §§6–18. Final column definitions and migrations depend on the decision gates in [architecture decisions](ARCHITECTURE_DECISIONS.md).

Implementation note (2026-11-19): V1 implements identity/scope storage. Scope tables reference `user_roles.id` as `user_role_id`, binding scope to an exact dated user-role grant rather than independently duplicating user/role identifiers. The parent grant must be effective as well as its scope. Role categories/catalogue capabilities are seeded without users or entitlements. Later V2/V3 increments below add the current operational subset; financial entities remain proposals. Migrations are verified in PostgreSQL Testcontainers, with no production deployment claimed.

V2 adds `users.must_change_password`, `user_roles.revoked_at`, a singleton `security_policy_lock` and hashed, expiring `login_rate_buckets`. User/role mutation services serialize on the lock, enforce versions/authority and append audit in their transaction. Role/scope changes increment affected account authorization versions. Revoked grants remain retained and are excluded from access checks. The V1→V2 upgrade and account/session integration suites pass against PostgreSQL 17.12. Production migration/runtime database identities and grants remain a deployment task.

V3 implements `members`, dated `group_memberships`, geography/group creator provenance, cycle/village-type triggers and the two explicit GEOGRAPHY_MANAGE/MEMBER_CONTACT_VIEW capabilities. Its `btree_gist` date-range exclusion constraint prevents overlapping same-person/same-group periods. Group/member JPA writes and scoped SQL projections now expose audited APIs. Contact reads are conditional, lists/counts filter before pagination, historical relationships are retained, and read/write policy locks protect against concurrent revocation or relocation. The upgrade chain through V3 and all 63 tests pass. Cross-group concurrency policy remains UNCONFIRMED by default; no mobile uniqueness or hard group-size rule is assumed. [Current domain contracts](../../backend/GROUPS_AND_MEMBERS.md).

## Common conventions

One PostgreSQL database with one application schema initially. UUID primary keys, human-readable references separately unique. Use `TIMESTAMPTZ` for events, `DATE` for effective business dates, UTF-8 text, and `BIGINT` optimistic versions on mutable aggregates. Actor references are foreign keys to retained users. Financial and audit foreign keys use RESTRICT rather than cascade deletion. Deactivation and end dating preserve history; avoid universal soft-delete flags.

Proposed INR money type: `NUMERIC(19,2)`, mapped to BigDecimal. Reject excess input scale before persistence instead of allowing silent database rounding. Intermediate interest precision, rate scale, rounding, residual handling and maximum business amount require bank confirmation; no interest is generated here. Nonnegative schedule components and strictly positive payment amounts receive CHECK constraints. Monetary values include currency fixed to INR initially. Use explicit NOT NULL, bounded text and allowed-state constraints when lifecycle definitions are settled.

## Identity, scope and reference data

| Table | Key attributes and relationships | Constraints / indexes |
|---|---|---|
| users | login_normalized, password_hash, active, preferred_language, optional member_id, authorization_version | Unique normalized login; optional member link unique; index member_id; no shared default password |
| roles | code, display_name, enabled, version | Unique code; administration is audited |
| permissions | code, description | Unique code; server-supported catalogue, not arbitrary executable rules |
| role_permissions | role_id, permission_id | Composite PK; index permission_id |
| user_roles | user_id, role_id, valid_from, valid_to, grantor_id | Dated non-overlapping equivalent grants; index user/date and role_id |
| user_group_assignments | user_id, role_id, group_id, valid_from, valid_to, grantor_id | Role-bound scope; indexed user/role/date and group_id; valid_to > valid_from |
| user_geography_assignments | user_id, role_id, geographical_unit_id, include_descendants, valid_from/to | Same validity rules; index unit and user/role/date |
| user_organization_assignments | user_id, role_id, valid_from/to, grantor_id | Explicit organization-wide scope; never inferred from a role name |
| geographical_units | parent_id, unit_type, code, name | Unique type/code within agreed namespace; parent index; reject cycles/type errors transactionally |
| shg_groups | code, name, registration_reference, formation_date, village_id, status, version | Unique code; village FK/index; indexes geography/status and name where justified |
| members | name, mobile, alternate_mobile, address, village_id, optional DOB, status | Mobile not unique identity; limit DOB collection; index normalized search fields after workload evidence |
| group_memberships | member_id, group_id, start_date, end_date, status | Unique same member/group/start; prevent overlapping same-pair intervals; group/active and member/date indexes |
| banks | code, name, active | Unique bank code under confirmed code scheme |
| bank_branches | bank_id, branch_code, name, address, IFSC where applicable | Unique bank/branch_code; IFSC validation/uniqueness policy to confirm; bank index |

Scope grants bind to role IDs so a financial permission from role A cannot accidentally inherit a wider assignment from role B. Role activation must also be effective through `user_roles`; assignment alone never grants a role. Organization scope grants require elevated administration. Group staff/leader displays derive from role-bound assignments; do not duplicate mutable leader or CO columns on groups. Assignment and membership overlap checks need database exclusion constraints or serialized parent locks after validity policy is agreed. Confirm whether members may belong to different groups concurrently and whether leaders are required to be members before adding stricter constraints.

## Loans, schedules and financial records

| Table | Key attributes and relationships | Constraints / indexes |
|---|---|---|
| shg_loans | group_id, branch_id, external_account_reference, sanctioned_amount, disbursed_amount, sanction/disbursement dates, lifecycle_status, current_terms_id, version | Index group/status, branch/reference; external-reference uniqueness namespace to confirm; serialize money-changing actions on this row |
| loan_term_versions | loan_id, revision, effective_from/to, retained bank terms, rate/method metadata, source_attachment_id, authorized_by | Unique loan/revision; no overwrite of applied terms; detect overlapping effective intervals |
| loan_schedule_versions | loan_id, revision, terms_version_id, source_attachment_id, effective_from, state | Unique loan/revision; one applicable version at a time under loan lock; retain superseded versions |
| loan_schedules | loan_id, schedule_version_id, installment_number, due_date, principal, interest, charges | Unique schedule_version/installment_number; nonnegative components; derived total; index loan/due_date and due_date/loan |
| repayment_submissions | loan_id, submitted_by, current_revision_id, state, transaction_id, version | Unique internal transaction_id; indexes loan/state, actor/time, state/submitted_at |
| repayment_submission_revisions | submission_id, revision, payment_date, amount, mode, bank_reference, receipt_reference, remarks, authored_by, submitted_at | Unique submission/revision; immutable once submitted; positive amount; reference search index for duplicate candidates |
| payment_verifications | submission_id, revision_id, actor_id, decision, reason, decided_at | Append-only; FK to reviewed revision; mandatory rejection/return reason; index submission/time |
| payment_approvals | submission_id, revision_id, verification_id, actor_id, decision, reason, decided_at | Append-only; unique successful approval per submission; approval must target the verified current revision |
| financial_ledger_entries | loan_id, approval_id, revision_id, entry_type, amount, posted_at, effective_date, reversal_of_id, actor_id, reason | Unique posting per successful approval; unique non-null reversal_of_id for full reversal proposal; positive magnitude and explicit type; index loan/date |
| repayment_allocations | loan_id, ledger_entry_id, schedule_id, principal_amount, interest_amount, charge_amount, reversal_of_id | Nonnegative component magnitudes; reversal represented by source posting type; same-loan composite FKs; index schedule and ledger; unique reversal_of_id for full compensation |
| payment_reversals | original_ledger_id, requested_by, reviewed_by, reason, state, evidence_id, decided_at | Proposed separately authorized workflow; unique accepted full reversal per original; preserve request/decision history |
| loan_balance_projections | loan_id, as_of_posting_id, component totals, version | Optional rebuildable read cache; never authoritative; updated in posting transaction if used |
| loan_closures | loan_id, requested_by, reviewed_by, approved_by, status, bank_closure_reference, closure_date, reason, evidence_id, version | One open request and one effective closure per loan; loan/state index; retained decisions/history |
| loan_closure_reviews | closure_id, actor_id, decision, reason, evidence_revision, decided_at | Append-only verifier/approver decisions, tied to exact evidence |
| bank_balance_observations | loan_id, statement_date, bank_reported_amount, source_attachment_id, captured_by | Proposed manual evidence, not automatic import or ledger adjustment; loan/date index |
| reconciliation_reviews | loan_id, observation_id, reviewed_by, review_date, discrepancy, resolution_reference, status | Immutable review snapshots/history; no posting by reconciliation alone |

Loan-term and schedule versions are supporting entities missing from the BRD's initial conceptual list but required to preserve authorized changes. `current_revision_id` must reference a revision of that same submission; migration ordering can add the composite FK after both tables exist. Ledger and allocation rows reference the approved revision, not mutable current fields.

Do not store bank_id on loans when branch_id determines it. Derive group_id on submissions from loan_id. Where loan_id is repeated on allocations for same-loan integrity, use composite candidate keys/FKs to enforce the repetition. Direct foreign keys and typed payment/closure evidence link tables are preferred over unenforced polymorphic `entity_type/entity_id` attachment ownership.

## Operational/support records

| Table | Purpose and integrity |
|---|---|
| follow_up_activities | Group, optional loan, assigned staff, occurrence date/method/outcome, next date; ensure any loan belongs to group; indexes group/date and assignee/next_date |
| notifications | Recipient, minimal message code/arguments, referenced resource, created/read timestamps, dedupe key; unique recipient/dedupe; index unread recipient/date; reauthorize resource when read |
| notification_jobs | Durable enqueue, attempt count, next attempt, processing lease; unique event/recipient/channel; index state/next_attempt |
| notification_preferences / reminder_rules | User language/channel preferences; permission-managed frequency, escalation, quiet hours; versioned changes; no SMS/WhatsApp integration initially |
| attachments | Random storage key, original filename metadata, detected media type, size, hash, quarantine status, uploader, retention; unique storage key; no public URL |
| repayment_evidence / closure_evidence | Typed links to exact revision/review; FKs prevent orphaned financial evidence |
| audit_logs | Actor, role/permission snapshot, scope snapshot, action, entity ID, correlation ID, reason, safe before/after fields, decision/posting reference, timestamp; append-only; indexes entity/time and actor/time |
| idempotency_records | Actor, operation, key, canonical request hash, result/resource ID, completion state/time; unique actor/operation/key; minimal response data; retention policy pending |
| password_reset_tokens | Hash, user, expiry, consumed_at; unique token hash; consume once under transaction; never store/log raw tokens |

Initial sessions may be process-local and invalidated by restart; no session database tables unless persistence is selected. Future shared JDBC sessions need Flyway-managed tables, explicit dependency review and compatible schema, not runtime DDL auto-creation.

## Financial integrity enforcement

Approval uses a consistent loan-first locking order followed by submission, schedule rows ordered by ID, and idempotency persistence. Reversal, closure, term amendments, schedule replacement and other loan mutations use the same loan lock. All command paths must follow it. READ COMMITTED plus these explicit locks is the initial proposal; test races on real PostgreSQL. Optimistic versions protect ordinary edits and stale clients.

Row CHECK constraints cannot enforce sums across allocations. A posting service validates component sums, same currency, approved state, available installment capacity and full posting/allocation conservation under the loan lock. Proposed default is full allocation before posting; unapplied credit/overpayment handling is blocked until confirmed. Add deferred constraint triggers where justified to enforce cross-row invariants at commit. Test privileged/direct-write threat paths. The application runtime DB role cannot UPDATE/DELETE ledger, allocation, decision-history or audit rows; narrowly scoped insert routines/triggers can guard posting links. Workflow state on submissions remains a mutable projection with append-only decisions.

Net installment allocations include original postings and negative compensating effects without changing original rows. A reversal never removes the original from historical totals or subtracts twice. Financial reconciliation compares ledger postings, allocations and projections by loan and period. Loan-schedule changes must not orphan allocations or rewrite historical due amounts; migration/reallocation policy is an unresolved gate.

## Flyway, indexes and lifecycle

All schema objects, permission seeds, indexes, checks, triggers and database grants are versioned in Flyway. No Hibernate update/create in production; validate mapping against migrated schema. Separate owner/migration/runtime/backup roles. No deleting applied migrations or Flyway clean in production. Use expand/contract changes and a migration lock/deployment job before application rollout. Validate migration checksums, both clean install and previous-release upgrades in CI. Large index creation and transactional/nontransactional migration behavior require reviewed migration plans.

Foreign-key referencing columns need explicit workload-appropriate indexes; PostgreSQL does not automatically index them all. Avoid indexing every status alone; prefer scoped composites, inspect representative query plans, and add partial indexes for open workflows/unread notifications. Do not partition initially. Confirm audit/financial retention before archival or anonymization; retain references when users leave. Backups must include attachments and encryption-key recovery.
