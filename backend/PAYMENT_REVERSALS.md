# Dual-Admin full payment reversals — V12

V13 update: [normalized bank-payment matching](BANK_RECONCILIATION.md) now treats original payments and their compensating reversals as separate historical bank events. Matching/unlinking never edits or reposts the original or counter-ledger. Bank-native adapters, full balance certification and partial reversal remain pending.

V12 adds retained reversal requests, private supporting documents, independent Admin decisions and exact compensating ledger/allocation records. It never edits the original approved payment, its facts, allocations or ledger. This is an internal monitoring/accounting correction, not a bank transfer or refund instruction.

Java 17, Spring Boot 4 and JUnit 6 remain unchanged. No dependency was added and no V1–V11 migration was rewritten.

## Scope and authority

Requesting and deciding each require **organization-level REPAYMENT_APPROVE and REPAYMENT_REVERSE**, plus current scoped REPAYMENT_VIEW for the source SHG. No existing role automatically receives the new reversal permission. Group-only grants cannot confer this Admin-side authority. Read-only history, ledger and clean supporting documents require scoped REPAYMENT_VIEW.

The requester cannot approve or reject their own request. Supporting evidence can be uploaded/scanned only by that requester while the request is pending. The second Admin reviews selected supporting documents and explicitly confirms the bank reversal/correction. Participation in the original payment does not itself bar a reversal participant: the required separation here is between the reversal requester/evidence author and its independent deciding Admin. Both identities, permission snapshots and reasons remain auditable.

Only a fully posted, unreversed payment on an ACTIVE loan can be requested/positively reversed. A posted payment on a SETTLED/CLOSED loan needs a separate reopening/closure-correction workflow; V12 does not silently reopen it. A pending request can still be rejected after closure. Full reversal only: clients cannot supply arbitrary reversal amounts, partial allocations, accounts or counter-entry directions.

One pending request is permitted per original posting. Rejected requests have no balance effect and remain immutable; a corrected request uses the next retained revision. No requester self-cancellation bypass is introduced; another authorized Admin can reject an invalid request. Once approved, that original posting cannot be reversed again. A new corrected payment is a separate claim requiring the normal evidence, verification, allocation and final approval flow.

## Request, supporting evidence and decision APIs

Base: `/api/v1/repayment-submissions/{submission}/reversal-requests`. Secure cookie sessions and CSRF apply. Request, upload and decision commands require Idempotency-Key; current authorization precedes replay. Cached responses acknowledge the original command and are not live state projections—read the request/source again for current state.

| Method/path suffix | Behavior |
|---|---|
| POST base | Body: `originalBatchId`, `expectedRequestRevision` (0 initially), `bankEvidenceReference`, `reason`. Returns 201 `requestId`, `submissionId`, new `revision`, `status=REQUESTED`. |
| GET base | Scoped history with `page`, `size` (max 100), newest revision first. |
| GET `/{request}` | Original target, bank reference, requester/time/reason, derived status and retained decision. |
| POST `/{request}/evidence` | Multipart `file`, `expectedRequestRevision` (the request's own revision), `reason`; requester only. Returns 202 small ID/request/status metadata; file starts QUARANTINED. |
| GET `/{request}/evidence` | Scoped paginated file metadata. |
| POST `/{request}/evidence/{id}/security-scan` | Requester starts configured private scanner; no caller-provided verdict is accepted. |
| GET `/{request}/evidence/{id}/content` | CLEAN/hash-verified content only; attachment, no-store, nosniff. |
| POST `/{request}/decisions` | Another authorized Admin decides APPROVED or REJECTED. Returns decision/request IDs, status and nullable reversalBatchId. |
| GET `/{request}/ledger` | Original-batch link and exact compensating entries, 404 for unposted/rejected requests. |

Request example (replace IDs):

```json
{
  "originalBatchId": "<posted-ledger-batch-uuid>",
  "expectedRequestRevision": 0,
  "bankEvidenceReference": "Bank correction notice or statement reference",
  "reason": "Recorded payment was confirmed as reversed by the bank"
}
```

Independent approval example:

```json
{
  "verdict": "APPROVED",
  "expectedRequestRevision": 1,
  "evidenceIds": ["<clean-supporting-document-uuid>"],
  "bankReversalConfirmed": true,
  "reason": "Checked the bank correction and original posting"
}
```

For rejection use REJECTED, an empty evidence list, false confirmation and a reason. Rejection requires no clean proof, so an invalid/tampered request can be resolved. Positive reversal requires one to ten distinct CLEAN files from that exact request, matching retained scan hashes and actual private blob contents. A reference alone does not satisfy supporting-evidence requirements. Scanning does not establish authenticity; Admin must verify the bank source.

Files reuse existing PDF/PNG/JPEG content/filename/dimension checks and 10 MiB limit, with at most ten files per request. Only server-generated UUIDs select private paths; owner-only blob permissions are preserved. Metadata/scans/selected hashes are append-only. A resolved request cannot gain documents, new scan verdicts or extra selected proof. Scanner IO runs outside DB transactions/locks; role/scope/pending-state/hash are rechecked afterward. Confirmed rollback removes newly written blobs; uncertain commit retains them. Upload retry caches IDs/status only, not filenames or document bytes.

## Compensating financial effect

The decision transaction locks authorization and the original loan/posting, rechecks pending request/revision, independent Admin, active unreversed target and selected clean proof, then inserts decision, exact evidence pins, counter-batch, all counter-entries and all allocation compensations with audit and idempotency. Any failure rolls everything back.

Every original entry is inverted once with the same amount, account, loan and installment:

- Original receipt-control debit becomes a receipt-control credit.
- Original installment-application credit becomes a matching debit.
- Original unapplied-control credit becomes a matching debit.

Every original official allocation receives one exact linked compensation. The entire receipt amount is reversed, including unapplied money. A wholly unapplied receipt reverses its two control entries and creates no fictitious installment compensation. There is no interest calculation, fee adjustment, bank settlement, cash movement or cross-loan transfer.

Original payment approval remains APPROVED and original draft status/version stay unchanged for audit. Submission/queue **effective** status becomes REVERSED; the original ledger read exposes `financialEffect=REVERSED` and `reversalBatchId`. Allocation-plan detail similarly reports REVERSED. The original entries and approval remain readable. Request and decision history are separate immutable events.

Financial projections now distinguish:

| Field | Meaning |
|---|---|
| postedReceiptTotal | Gross original approved receipts; includes subsequently reversed receipts. |
| reversedReceiptTotal | Full compensating receipt amounts. |
| netReceiptTotal | Gross less reversed, equal to net applied plus net unapplied. |
| appliedTotal / installment appliedAmount | Original official allocations less exact compensations. |
| unappliedTotal | Unreversed unapplied control amounts. |
| scheduledUnpaidTotal / unpaidAmount | Approved schedule minus net applied amounts. |

Balance basis is now APPROVED_SCHEDULE_MINUS_NET_POSTED_ALLOCATIONS. Restored amounts become due/overdue according to the schedule date and may be consumed by a newly approved legitimate payment; the service **and database** over-allocation checks use net allocations. These are still unreconciled schedule projections, not bank-confirmed principal balances. Loan status remains ACTIVE; no closure/reopening is inferred.

## Database safeguards

V12 creates immutable request/decision/evidence/scan/proof tables, compensating batch/entry/allocation tables and an effective-allocation view. Exact source/amount/loan FKs, original-batch/entry/allocation uniqueness and loan/original-posting locks prevent repeated or competing reversal. Insert guards enforce independent organization authority, current pending source, owner-only evidence and clean proof pins. Counter-entries must exactly invert original entries; allocation compensations must match original approvals and amounts. Creation-transaction windows prevent later extension of a posted counter-batch.

Deferred reconciliation requires supporting proof, one exact compensating batch, all and only original entries/allocations, and equal debits/credits/full receipt. Rejected decisions cannot post money; approved decisions cannot commit incomplete compensation. All original retention controls remain in place. Authorization is rechecked on retry and after scanner IO; sensitive bank references, filenames and contents are excluded from safe audit changes.

## Remaining boundaries and validation

Partial reversal, reversal of a reversal, source/request editing, bank-statement import/matching, unapplied-money application/refund and settled/closed-loan reopening are not implemented. Because no unapplied disposition workflow exists yet, full receipt reversal can compensate its entire original unapplied portion; any future disposition workflow must add dependency/unspent-funds controls before enabling reversal of used credit.

Bank reconciliation needs an actual lender export/sample or an explicitly agreed import schema. Cross-claim duplicate review and operational production acceptance remain pending. Positive evidence-dependent reversal tests use the deterministic scanner protocol fixture; HTTPS smoke validates startup, zero-posting net projections, missing-authority gates and existing TLS/quarantine protections, not positive reversal through a real ClamAV engine.
