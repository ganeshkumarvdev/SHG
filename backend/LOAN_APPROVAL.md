# Admin loan approval and allocation settings — V9

V11 update: [Admin-only final payment review and atomic posting](PAYMENT_POSTING.md) now consume active approved MANUAL loan snapshots. Loan approval alone still posts no money and automatic allocation remains gated. Later final-payment implementation notes supersede the historical remaining-work statements below.

Policy update (2026-11-23): final **payment** approval is Admin-only, with a separate verifier and no contributor self-approval. The client delegated application repayment choices, now recorded in [the bank-backed policy](../docs/architecture/BANK_REPAYMENT_POLICY.md). Actual bank terms remain authoritative. This documentation update does not implement payment posting or remove V9's automatic-allocation activation gate; remaining-decision notes below are historical where superseded.

Java 17, Spring Boot 4 and JUnit 6 remain unchanged. No dependency was added. This increment approves **loans**, not payments; no financial ledger, payment allocation or balance calculation is introduced.

## Authority and lifecycle

The new dynamically assignable `LOAN_APPROVE` permission requires an effective organization assignment for settings selection and loan approval. A group-scoped grant alone is insufficient. Read endpoints require effective `LOAN_VIEW` for the loan's group. There are no role-name bypasses and no automatic grants to existing roles. Admin must explicitly grant the capability through the existing RBAC workflow.

An SHG can have multiple loans. Each loan requires its own approval. DRAFT loans can be recorded by existing authorized registrars; selecting allocation mode at creation requires organization-level `LOAN_APPROVE` in addition to scoped `LOAN_CREATE`. Omitting mode retains an **unconfigured draft**, never an assumed manual or automatic default. This preserves existing clients and legacy drafts while preventing approval without explicit Admin selection.

Allocation settings are immutable versions with actor, time and reason. MANUAL is eligible for loan approval. AUTOMATIC is retained as Admin intent with `RULES_UNCONFIRMED`; activation returns 409 until an approved automatic calculation policy is implemented. The application never assumes oldest-first or a principal/interest priority. Changing the setting on a DRAFT increments the loan version and retains prior selections. No post-approval policy-change workflow exists yet.

Approval requires DRAFT status, expected loan version, active lender/branch, a group outside CLOSED/CLOSURE_PENDING, the latest effective terms, latest effective nonempty schedule belonging to those terms, and latest MANUAL setting. The loan is locked; approval source, ACTIVE transition, audit event and idempotency result commit in one service transaction. Group lifecycle is independent: approving a loan does not activate the group. Approval does not infer disbursed money from sanction or assert a reconciled balance.

The retained approval pins exact source IDs and the pre-approval loan version, with actor, timestamp, business date and reason. Approved context is frozen in PostgreSQL and the API. The database also prevents activation without a retained approval, approval without activation, mismatched snapshots and mutation/deletion/truncation of settings or approvals. No existing V1–V8 migration is rewritten. Historical ACTIVE loans are not silently approved or configured by V9; they need a separately designed reconciliation/migration process before financial posting.

## API

All unsafe requests require the existing secure session, CSRF token and `Idempotency-Key`; authorization is checked again before replay. Invalid expected version/lifecycle or unavailable approval prerequisites produce 409. Group-only administrative authority produces 403; inaccessible read resources produce 404.

| Method and path | Request / result |
|---|---|
| POST `/api/v1/groups/{group}/loans` | Existing registration body plus optional `allocationMode`: `MANUAL` or `AUTOMATIC`. Initial mode selection shares the registration transaction and reason. |
| POST `/api/v1/loans/{loan}/allocation-settings` | `mode`, `expectedVersion`, `reason`. Returns 201 with `settingId`, `loanId`, `revision`, `loanVersion`. |
| GET `/api/v1/loans/{loan}/allocation-settings?page=0&size=20` | Scoped paginated history, newest revision first; includes mode, calculation status, selector, timestamp and reason. Empty means unconfigured. |
| POST `/api/v1/loans/{loan}/approvals` | `termsVersionId`, `scheduleVersionId`, `allocationSettingId`, `expectedVersion`, `reason`. Returns 201 with `approvalId`, `loanId`, updated `loanVersion`, `status=ACTIVE`. |
| GET `/api/v1/loans/{loan}/approval` | Retained approval; 404 when absent or inaccessible. |

Example approval after registration version 1 and schedule capture version 2:

```json
{
  "termsVersionId": "<current-terms-uuid>",
  "scheduleVersionId": "<current-schedule-uuid>",
  "allocationSettingId": "<latest-manual-setting-uuid>",
  "expectedVersion": 2,
  "reason": "Admin checked the bank source and selected settings"
}
```

IDs above are placeholders. Obtain the actual source IDs from registration, schedule capture and settings history. Selecting settings after registration increases the expected version by one.

## Remaining financial work

Manual payment allocation by permitted Admin/Leader/Assistant, final independent payment approval, official ledger posting and derived dues remain pending. Receipt proof and verification continue to be non-posting. Automatic allocation needs bank-confirmed ordering, component priority, partial/excess payment and reversal rules. Whether one independent verifier may also be final approver remains a client decision. Loan approval may be performed by the loan registrar when that person holds organization authority; payment contributor self-review restrictions remain unchanged.
