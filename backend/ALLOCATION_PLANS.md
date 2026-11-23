# Non-posting manual allocation plans — V10

V12 update: an exactly compensated selected plan now reads `officialEffect=REVERSED`; the original PREPARED plan and all its source pins remain retained. Net remaining-amount checks belong to final posting/reversal workflows, not preparation. [Reversal contract](PAYMENT_REVERSALS.md).

V11 update: [final Admin decisions and atomic posting](PAYMENT_POSTING.md) now select exact plans. Preparation itself remains non-posting and immutable. Plan detail shows `officialEffect=POSTED` for the exact positively approved plan, otherwise NONE. `plan.status` stays PREPARED as the retained preparation event; submission/final-decision status identifies approval. Earlier statements that final posting is unimplemented describe V10 only.

This increment implements preparation and previews only. A retained plan has status **PREPARED**, never APPROVED or PAID. Preview returns **PREVIEW** and persists nothing. Neither changes payment status, draft/loan version, installments, bank balances, dues or ledger. Final payment approval is reserved for Admin under the [selected bank policy](../docs/architecture/BANK_REPAYMENT_POLICY.md) and is not implemented here.

## Preconditions and permissions

- Current source submission must be VERIFIED, with its exact immutable facts and verification decision. DRAFT, SUBMITTED, returned, rejected and superseded requests are ineligible.
- Loan must be ACTIVE with a retained Admin approval, matching current terms/schedule and approved MANUAL allocation setting. Historical ACTIVE rows lacking approval are ineligible. Automatic allocation remains gated.
- Both `REPAYMENT_VIEW` and new `REPAYMENT_ALLOCATE` must cover the source's group to preview or prepare. Intended preparers are Admin, SHG Leader and Assistant through explicit assignments; names do not bypass authorization. No automatic role grants are introduced.
- Scoped `REPAYMENT_VIEW` suffices to read retained plan history/detail and eligible installment facts. Author-only record permission does not expose another person's plan or its source reference.
- Current receipt hashes and clean scan results are rechecked against private blobs for preview and preparation. Plan creation cannot bypass a receipt that became unavailable or changed after verification.

## Amount and source rules

Amounts are exact positive JSON decimal strings per selected line. Unapplied amount is nonnegative. Distinct installment IDs must belong to the approved schedule of the same loan. No line exceeds that installment's **original scheduled total**. Lines plus unapplied amount must equal the verified receipt exactly. An empty line list is valid only when the entire receipt is proposed as unapplied.

This ceiling is not an outstanding-balance check. Plans do not reserve installments; multiple proposals may compete for the same amount. Future final posting must lock and recheck official allocations and unapplied balances. The API deliberately labels its basis `ORIGINAL_SCHEDULE_TOTALS_ONLY` and detail returns `officialEffect=NONE`. It never fabricates principal/interest/charge splits, installment settlement or bank-confirmed balances.

Future installments are those due after the retained payment date. They require explicit `advanceRequested=true`, retained bank-source reference and later final Admin bank-evidence review. This flag records a request, not permission from the bank or an approved prepayment. Preparers may propose manual bank-supported selection; date/number sorting makes output deterministic and does not enforce a universal repayment priority. No automatic oldest-due allocation engine is introduced.

Each plan pins submission, immutable facts revision, VERIFIED decision, loan approval, approved schedule, allocation setting and exact amounts. Bank-source reference, preparer, time, reason and advance intent remain retained. The source's original author stays unchanged. Every retained plan preparer must be treated as a contributor by the future final-approval guard; final Admin must also differ from the verifier. Existing independent verification covers payment facts/receipt before these allocation proposals; final Admin allocation review remains a separate required gate.

## API

Base: `/api/v1/repayment-submissions/{submission}`. Existing secure session/CSRF controls apply. Preparation additionally requires `Idempotency-Key`. Permission/scope is checked before replay, which returns the original small ID/revision result without adding history. Preview is a POST with CSRF and no mutation/idempotency requirement.

| Method/path suffix | Behavior |
|---|---|
| GET `/allocation-installments?page=0&size=20` | Eligible approved schedule facts: IDs, numbers, due dates and original totals; scoped count/page. |
| POST `/allocation-previews` | Validate proposed request, return exact totals and source pins, persist nothing. |
| POST `/allocation-plans` | Append retained revision and lines; return 201 `planId`, `submissionId`, `revision`, `status=PREPARED`. |
| GET `/allocation-plans?page=0&size=20` | Retained plan header history, newest revision first. |
| GET `/allocation-plans/{plan}` | Header and selected lines with source schedule facts; `officialEffect=NONE`. Old plans remain readable subject to current scope. |

Preview and preparation share this body:

```json
{
  "expectedDraftVersion": 3,
  "expectedPlanRevision": 0,
  "lines": [{ "installmentId": "<approved-schedule-installment-uuid>", "amount": "1000.00" }],
  "unappliedAmount": "200.00",
  "advanceRequested": false,
  "bankSourceReference": "Bank receipt or allocation instruction reference",
  "reason": "Prepare manual allocation for independent Admin review"
}
```

The example assumes a verified receipt of 1200.00; it is not a fixture or a proposed bank term. Replace the placeholder UUID with the eligible schedule ID. Use current draft version from submission detail. `expectedPlanRevision=0` means no plan exists; each saved revision increments it. Preparing a revision does not change the draft version. A stale version/revision, mismatched totals, exceeded scheduled total or missing advance request produces 409. Duplicate/zero lines, numeric money and missing required fields produce 400. Inaccessible sources or foreign installments produce 404. History pagination is bounded to 100; proposals are bounded to 1000 lines.

## Transactions and database protections

Preparation locks authorization, source loan and current VERIFIED draft, checks optimistic plan revision, revalidates source/proof, inserts header and lines, appends audit and completes idempotency within one transaction. Audit failure rolls all of it back. Audit excludes bank-source references and receipt contents.

Flyway V10 adds `repayment_allocation_plans` and `repayment_allocation_plan_lines`. Same-loan/source composite foreign keys pin facts, positive verification, approval/setting/schedule and installment. Unique source/revision and plan/installment constraints prevent duplicate history numbers and lines. Insert guard requires current verified facts and approved active manual loan. Deferred checks reconcile exact amounts, cap line count and enforce schedule ceilings/advance intent. Headers/lines cannot be updated, deleted or truncated. A retained transaction ID restricts line insertion to the header's creation transaction, preventing later extension of an old selection.

V1–V9 are unchanged. Future allocation-policy revisions, Admin final approval/posting, reversal and reconciliation require new migrations; no existing plan is silently promoted to a financial transaction.

## Validation scope

PostgreSQL-backed tests cover non-posting previews and plans, partial/unapplied/advance requests, retained corrections/replay, stale state and races, scope/permission isolation, bank approval prerequisites, source receipt integrity, audit rollback and database immutability/reconciliation/frozen lines. Positive scanning uses the existing deterministic ClamAV protocol fixture. Docker HTTPS smoke verifies V10 startup and the existing quarantined-proof submission gate; it does not positively exercise allocation preparation or financial posting through a real scan engine.
