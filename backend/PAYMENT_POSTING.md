# Admin final payment decisions and atomic posting — V11

V12 update: [dual-Admin full reversals](PAYMENT_REVERSALS.md) now record exact immutable compensation. Posting caps and applied/unapplied projections use net amounts; summaries add reversedReceiptTotal/netReceiptTotal while postedReceiptTotal remains gross. Original ledger reads expose effective reversal status and counter-batch link; original approvals/entries remain unchanged. Earlier reversal-pending statements below describe V11 only.

V11 implements Admin-only final approval, return/correction and rejection after independent verification. Positive approval posts exact official installment allocations and a balanced **internal receipt-control ledger**, atomically with source status, audit and idempotency. It does not invent lender interest/component allocation, a bank general ledger, principal balances or bank reconciliation.

Java 17, Spring Boot 4 and JUnit 6 remain unchanged. No library was added. Existing V1–V10 migrations are unchanged.

## Authority and independence

Final decisions require effective organization-level `REPAYMENT_APPROVE` plus scoped `REPAYMENT_VIEW` for the source group. A group/geographical approval grant alone is insufficient. This is an Admin-side capability through dynamic RBAC, not a hard-coded role-name bypass. No existing role is automatically granted authority. Final rejection additionally requires scoped `REPAYMENT_REJECT`.

The actor cannot be the original intake creator, submitter, any retained facts editor, any retained allocation preparer for that draft, or the current verifier. A previous allocation preparer remains excluded even after someone else prepares the latest plan. If the eligible independent Admin is unavailable, the payment stays pending; there is no emergency self-approval bypass. Current authority and independence are rechecked before idempotent replay.

## API

All unsafe requests require the existing secure session, CSRF token and `Idempotency-Key`.

| Method/path | Contract |
|---|---|
| POST `/api/v1/repayment-submissions/{submission}/approval-decisions` | Decide the current VERIFIED claim. Returns 201 with `approvalId`, `submissionId`, `draftVersion`, `status`, nullable `ledgerBatchId`. |
| GET `/api/v1/repayment-submissions/{submission}/approval` | Retained final decision and actor/time/reason/confirmation flags; scoped view required, 404 when absent/inaccessible. |
| GET `/api/v1/repayment-submissions/{submission}/ledger` | Posted batch and entries; scoped view required, 404 for unposted/negative claims. |
| GET `/api/v1/loans/{loan}/financial-summary` | Exact posted receipt/applied/unapplied and scheduled-unpaid totals; both LOAN_VIEW and REPAYMENT_VIEW must cover this group. |
| GET `/api/v1/loans/{loan}/financial-installments?page=0&size=20` | Approved schedule facts, applied/unpaid amounts and schedule-date state; same read authority, max page size 100. |

Example request for current source version 3 and latest plan revision 1:

```json
{
  "verdict": "APPROVED",
  "planId": "<latest-prepared-plan-uuid>",
  "expectedDraftVersion": 3,
  "expectedPlanRevision": 1,
  "bankAllocationConfirmed": true,
  "advanceApproved": false,
  "reason": "Checked payment receipt and bank allocation instruction"
}
```

Use actual IDs and current versions. Verdicts are APPROVED, RETURNED_FOR_CORRECTION and REJECTED. Both confirmation flags are required booleans. Positive approval requires an explicit bank-allocation confirmation, current exact plan and explicit advance approval when selected installments fall after the payment date. These are retained Admin attestations based on bank evidence, not an automatic authenticity or regulatory check.

Negative decisions may omit `planId`, use the current plan revision count (0 if absent), and set confirmation flags false. They still require a current VERIFIED source and independent Admin. They can resolve tampered/unavailable proof or a loan no longer open for posting without passing positive proof/bank-context checks. Negative decisions never post money.

Expected-state, latest-plan, missing positive bank/advance confirmation and insufficient remaining scheduled amount return 409. Ineligible authority/independence returns 403; inaccessible resources/foreign plan return 404. Invalid fields return 400. Replay returns the original small result without another posting, but only after current authorization checks. Changed payload under the same key returns 409.

Submission detail and queue now derive status from the final decision before the original verification decision. `decision` in submission detail remains the retained **verification** event; GET `/approval` supplies the separate final event. APPROVED is a supported queue filter. Approved facts cannot be edited/cancelled. A returned claim requires a new retained facts revision, revision-bound proof, submission and independent verification before another final decision. Prior decisions/plans remain accessible with current scope. A rejected claim is terminal.

Allocation plans remain preparation records; their historical `plan.status` stays PREPARED. Detail `officialEffect` becomes POSTED only for the exact plan selected by a positive final approval. Older/unselected plans have no official effect. Approval closes further plan preparation for that source.

## Atomic financial effect

Positive service transaction:

1. Lock current authorization, loan and VERIFIED draft; recheck independent Admin authority and source version.
2. Require latest plan, approved ACTIVE MANUAL loan with unchanged exact bank terms/schedule/setting and source verification pins.
3. Re-read clean receipt files and retained hashes. Confirm manual bank allocation and any advance instruction.
4. Lock selected installments in stable ID order and compare proposed amounts against original scheduled totals minus **official posted allocations**.
5. Insert immutable final approval, exact official allocations, receipt batch and balanced entries.
6. Change source to APPROVED/version+1, append safe audit and store idempotency result; commit all together.

A competing claim cannot consume the same remaining amount twice. A stale plan must be replaced with a retained correction (for example, reduce allocation and leave excess unapplied), not silently trimmed or moved to another installment. Only the exact selected plan is posted.

Internal control ledger mapping:

| Side/account | Amount |
|---|---|
| DEBIT — RECEIPT_CONTROL | Full approved receipt amount |
| CREDIT — INSTALLMENT_APPLICATION | Each exact approved installment allocation |
| CREDIT — UNAPPLIED_CONTROL | Positive unapplied remainder, if any |

Debits and credits equal the receipt exactly. These control accounts reconcile captured receipts and their application; they are **not** the lender's cash, interest-income, fees or principal accounts. The system does not infer component splits from total-only schedules. A wholly unapplied receipt creates two ledger entries and no installment allocation; it does not reduce scheduled dues. Applying/refunding unapplied money requires a later controlled workflow.

`postedReceiptTotal` includes all positively approved receipt batches. `appliedTotal` includes official installment allocations only. `unappliedTotal` is tracked separately. `scheduledUnpaidTotal` means approved schedule total minus official allocations; it is not outstanding principal or bank-confirmed debt. Projections return `bankReconciled=false` until reconciliation is implemented. Aggregated totals are exact decimal strings; no floating-point arithmetic or rounding is introduced.

Installments report NO_SCHEDULED_AMOUNT for zero scheduled totals, PAID when fully applied, otherwise DUE on the due date, OVERDUE after it and UPCOMING before it using the configured business date. These are schedule-date reporting states, not regulatory NPA/SMA classifications, a penalty engine or a holiday/grace-period interpretation. No fees or interest are added.

## PostgreSQL integrity

V11 adds immutable `payment_approvals`, `repayment_allocations`, `financial_ledger_batches` and `financial_ledger_entries`. Composite FKs bind exact verified source, selected plan, same-loan approved schedule and exact proposed line amounts. Source approval and ledger batch are unique. Checks and partial unique indexes enforce account/side/selection structure.

Insert guards require independent organization authority, current VERIFIED source and latest plan; positive decisions require active approved MANUAL bank context and confirmation flags. Official allocation guards lock loan/installment and reject cumulative over-allocation. Transaction IDs prevent adding allocations or ledger entries to a previously committed approval/batch. All records reject update/delete/truncate.

Deferred reconciliation checks require one exact batch, all and only selected allocations, matching installment credits, correct unapplied credit and equal receipt/debit/credit amounts. Deferred workflow checks require parent status and retained final decision to agree. Approval cannot commit without posting/status, and a negative decision cannot contain posting. Audit failure rolls back every business row and source transition.

## Remaining implementation boundaries

Dual-controlled compensating reversals, application/refund of unapplied money, bank-statement import/reconciliation and cross-claim duplicate-candidate review remain pending. Idempotency/source uniqueness prevents repeat posting of a source; it does not prove that two separately entered claims represent different bank transactions. Admin must verify bank transaction identity during manual review until reconciliation tooling is delivered. No blanket uniqueness assumption is made for reference text, amount, date or receipt hash.

Automatic allocation, component-level principal/interest/charge posting, bank-confirmed principal balances, rescheduling, settlement and formal closure are not introduced. Approved rows cannot be edited to simulate these operations. This is an implemented financial increment, not a statement that the full backend or production operational controls are complete.

PostgreSQL-backed tests exercise positive posting and negative decisions using the deterministic ClamAV protocol fixture. HTTPS Compose smoke covers V11 startup, zero-posting financial projections, final-approval authority denial and existing TLS/session/receipt-quarantine controls. It does not positively post through a real ClamAV engine.
