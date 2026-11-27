V18 supports formal full-settlement loan closure after zero approved scheduled dues, no unapplied/pending finance, complete imported bank/payment matching and independently confirmed bank-zero/charges/closure evidence. It writes no money, waiver or allocation and does not close the group. See [closure contract](../../backend/LOAN_CLOSURE.md).

Current implementation addition: follow-up contact observations and missing-payment reports are retained through V14 revisions. They do not create payments or alter official ledger/due calculations. See [follow-up contract](../../backend/FOLLOWUPS.md).

# Financial workflow and invariants

V13 adds [bank-statement payment matching](../../backend/BANK_RECONCILIATION.md): strict normalized CSV staging, exact overlap/conflict checks, independent Admin association to original/compensating events and retained withdrawals. Imports/matches never post money or alter balances. Summaries expose unmatched items, booking-versus-internal-date timing differences and payment-only coverage, with bankBalanceCertified=false. Full closing/principal balance review and lender-specific adapters remain separate gates before formal closure.

V12 now adds [full compensating reversals](../../backend/PAYMENT_REVERSALS.md): two Admins, retained bank reference and mandatory clean supporting documents, exact inversion of every original entry/allocation, atomic audit/retry controls and net remaining-amount checks. Original APPROVED facts/ledger remain immutable; effective reads become REVERSED and net dues are restored. Rejection posts nothing. Bank reconciliation, partial reversal, credit disposition and closed-loan reopening remain pending.

V11 now implements [Admin-only final decisions and atomic financial posting](../../backend/PAYMENT_POSTING.md): independent Admin confirms current bank-backed manual plan/proof, remaining schedule amounts are locked/rechecked, exact allocations and balanced receipt-control ledger commit with APPROVED status, audit and retry result. Return/reject is non-posting and retained. Unapplied money does not clear installments; summaries distinguish scheduled unpaid totals from bank debt/principal. Reversal, bank reconciliation, duplicate-candidate tooling and unapplied-money disposition remain pending.

V10 now prepares [non-posting manual allocation plans and previews](../../backend/ALLOCATION_PLANS.md). VERIFIED current sources and active Admin-approved MANUAL loans are required; exact approved installments, receipt proof, amounts and unapplied excess are pinned. Every revision is retained. Plans have no balance effect and do not reserve installments or invent component splits. Advance intent needs later final Admin bank-evidence review. Final payment approval/posting, official balances, reconciliation and reversals remain pending.

Selected repayment rules (2026-11-23): [bank-backed repayment policy](BANK_REPAYMENT_POLICY.md). Final payment approval belongs to Admin only, distinct from the verifier and contributors. Application choices now cover lender-compatible oldest-due suggestions, partial payments, unapplied excess and controlled reversals. Lender component priority and formulas still require the actual loan's bank source. This policy specification does not change V9 runtime behavior or enable ledger posting/automatic activation.

V9 now implements Admin-side loan approval and versioned per-loan allocation settings: [exact workflow](../../backend/LOAN_APPROVAL.md). Admin can choose the mode at registration or explicitly configure an existing DRAFT. Current effective terms, a matching nonempty bank schedule and the latest MANUAL setting are pinned by approval before atomic activation. Each loan in an SHG is approved separately. Automatic intent can be retained, but activation remains gated on confirmed calculation rules. Payment approval, actual allocations, official ledger and due calculations remain pending.

Current client clarifications and V8 implementation boundaries: [Client workflow clarifications](CLIENT_WORKFLOW_CLARIFICATIONS.md). Admin selects manual or automatic allocation per loan at creation; Admin, assigned Leader and Assistant are eligible manual allocators. Automatic posting requires confirmed bank allocation rules. Scoped managers can now retain corrections to others' draft facts; all facts contributors are excluded from verification.

Latest implemented workflow (2026-11-21, V7): [PAYMENT_REVIEW.md](../../backend/PAYMENT_REVIEW.md) now provides non-posting submission with exact facts/clean-proof pins, independent verification, return/correct/resubmit, rejection and scoped queues. The author cannot self-review. Returned facts need a new retained revision and clean proof before resubmission. Verification never approves/posts/activates a loan or changes official balances. DRAFT/ACTIVE loan capture can undergo this non-posting review; settled/closed loans block new requests/decisions. Bank context/receipt integrity are required for positive verification; negative return/rejection can resolve changed/unavailable evidence. Earlier notes and the approval/ledger flow below remain historical/planned as indicated.

Status: proposed controls based on BRD §§9–14,17–18. Interest formulas, repayment priority, excess-credit treatment and bank settlement logic are deliberately undefined until bank/client confirmation.

## Registration and obligations

Record sanctioned and disbursed amounts separately, lender branch, external account reference, dates and retained bank terms. Do not infer a debt or repayment schedule solely from sanctioned amount. Confirm staged disbursements before finalizing the loan model. Bank-issued schedules are authoritative input; controlled manual entry with source evidence is the first proposal. Activation requires validated terms and schedule evidence. Schedule generation remains gated on confirmed bank formulas. Record authorized term/schedule revisions with effective dates; never overwrite obligations already referenced by postings.

## Submission lifecycle

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> SUBMITTED: submit
    SUBMITTED --> VERIFIED: verify current revision
    SUBMITTED --> RETURNED_FOR_CORRECTION: return with reason
    SUBMITTED --> REJECTED: reject with reason
    VERIFIED --> APPROVED: authorize and post atomically
    VERIFIED --> RETURNED_FOR_CORRECTION: return with reason
    VERIFIED --> REJECTED: reject with reason
    RETURNED_FOR_CORRECTION --> SUBMITTED: submit new retained revision
    APPROVED --> REVERSED: approved compensating transaction
```

Draft support is optional; direct submission may create the first submitted revision. Return/correction retains prior data and decisions, creates a new revision, and always requires fresh verification. Rejected submissions are terminal under the proposed workflow; replacement submissions link to the rejected source. Confirm this policy before implementing resubmission endpoints. Submitted/verified payment details are immutable. No financial posting occurs at draft, submission or verification.

Record payment date, positive decimal amount, currency, mode, bank reference/receipt when available, private evidence links and remarks. Actor/time/group are derived from authenticated identity and persisted loan relationships. A submitter cannot supply approval state or official balance.

## Current capture implementation — 2026-11-19

Bank/branch management and group-scoped draft registration now retain separate sanctioned/disbursed amounts and bank-supplied terms. New immutable term and schedule revisions require expected loan version and idempotency key. A schedule captures its own bank dates/amounts; component breakdown is either fully supplied and exactly balanced or unknown. Effective terms selection does not prematurely apply future captures. Database append-only triggers and same-loan foreign keys protect retained snapshots. Full account references need scoped LOAN_ACCOUNT_VIEW. [Implemented API and integrity contracts](../../backend/BANKS_AND_LOANS.md).

These are captured facts: no activation, official payment, financial ledger, outstanding, overdue or closure computation is implemented. The submission/approval workflow elsewhere in this document remains proposed and gated by client/bank answers.

## Approval transaction

1. Validate request shape, authentication, permission/scope and idempotency key. Resolve loan identity without trusting client group IDs.
2. Begin service transaction. Acquire policy guard if used; lock loan, submission, then relevant installment rows in stable order. Every competing financial command follows this order.
3. Recheck current account, role/scope, immutable submitter identity, verified revision, loan lifecycle and expected version. Confirm approved allocation policy and clean immutable evidence. A stale return/correction invalidates the former verification.
4. Check duplicate candidates and required bank proof. Resolve blocked ambiguity through recorded review, not a silent override.
5. Validate explicit allocation components against the bank-confirmed policy and available obligations. No assumed FIFO, interest-first, pro-rata or automatic advance allocation. If valid policy/evidence is missing, approval cannot proceed.
6. Insert approval decision, original ledger posting, component allocations, audit event and notification/job rows; update submission state and any rebuildable balance projection in the same transaction. Unique constraints prevent multiple original postings for a submission.
7. Persist idempotency result in the same transaction and commit. Delivery workers process committed notifications; no external call happens while holding money locks. Any failure before commit rolls back all effects.

## Idempotency and duplicates

Require an idempotency key for submission, approval, reversal and closure decisions. Scope the key to actor and operation, store a canonical request hash and resulting resource. Same key/same payload returns the original result after current authorization; same key/different payload returns conflict. Concurrent identical requests resolve through uniqueness and bounded retry after rollback, not two approvals. Never return another user's cached financial response. Permanent posting uniqueness survives idempotency-record expiry; key retention/retry window must be agreed.

Internal UUIDs and HTTP retry protection do not prove a real-world payment is unique. Bank-reference normalization and uniqueness depend on bank/mode/account namespace. Before that rule is confirmed, index references for duplicate warnings and require review of matches on reference, amount/date/loan, receipt and evidence hash. Identical amounts on a date can be legitimate. Reference-less cash payments need an agreed receipt/control process; do not invent a universal unique tuple that blocks legitimate payments.

## Amounts, allocations and reporting

Use BigDecimal and NUMERIC, exact decimal DTO strings, positive magnitudes and explicit posting type. Proposed original posting allocation components sum exactly to the approved payment amount; all components nonnegative. Outstanding per installment equals its scheduled components minus net approved allocations, with compensations restoring the reversed components. One installment can receive multiple partial payments; one payment can span multiple installments under approved rules. Over-allocation, negative outstanding and unapplied overpayments are rejected pending a confirmed excess-credit design.

Scheduled remaining amount, scheduled remaining principal/interest/charges, approved paid amounts, and bank-reported settlement amount are separate values. Do not claim scheduled principal equals actual bank principal where bank accrual or restructuring differs. Ledger scope is an approved repayment subledger, not a general double-entry accounting system. Disbursement registration is retained loan data, not an unapproved repayment ledger posting. A full cashbook/general ledger requires additional requirements.

Overdue is a derived condition: an installment has remaining due after its due date plus an explicitly approved grace policy. Proposed no grace is not a production rule until agreed. Due today is distinct from overdue; partial and overdue can coexist as separate amount/status indicators. Evaluate using the agreed business timezone, not server-local midnight. Store loan lifecycle separately from computed overdue state; a closed loan is not reopened by a scheduled status job.

## Reversal and correction

An approved payment is never edited or deleted. Proposed initial reversal is full, separately requested and authorized with reason/evidence and separation of duties. Lock the same loan/submission, validate it has not been reversed, insert a compensating ledger entry and matching compensating allocation rows, retain original posting, append decisions/audit and notify. Prohibit reversing a reversal; a corrected payment is a new submission referencing the original/reversal. Partial reversal, closed-loan reversal, accounting-period restrictions and emergency authority are unresolved; block these paths until approved. Reports show gross originals, reversals and net totals distinctly.

## Reconciliation and closure

Initial release retains a manually captured bank balance/date, statement evidence, reviewer, discrepancy and resolution. Reconciliation never silently changes the ledger. Missing repayments follow normal submit/verify/approve; other bank differences need explicit adjustment policy before posting. Automated statement import/matching remains later scope.

Closure stages: request → evidence verification → authorized approval/rejection/return. Require settled agreed obligations/charges, no unresolved submissions/reversals, reconciled balance, bank closure evidence and retained reference/date. Verification/approval rechecks exact evidence revision. Closure approval obtains the loan lock and rechecks eligibility to prevent races with repayments or reversal. Freeze financial mutations on closed loans; reopening requires a separately approved future policy. Zero scheduled balance alone is insufficient. Closing a loan never closes its group.

## Confirmed proof and implemented intake — 2026-11-21

The client requires a payment screenshot, image, PDF or receipt for every repayment, with Admin/SHG Leader/Assistant as intended verifier categories under explicit permission and scope. Self-verification and final approval authority remain unanswered. [REPAYMENT_INTAKE.md](../../backend/REPAYMENT_INTAKE.md) specifies the implemented preliminary drafts and private proof pipeline.

V5/V6 retain author-owned revisions/cancellation and exact revision-bound evidence. Only a matching clean hash-verified receipt can satisfy the mandatory upload-readiness gate; a correction cannot silently reuse proof attached to earlier facts. Unknown/rejected scanner outcomes cannot be downloaded. Scanner IO holds no financial locks and clearance reauthorizes the caller. Security clearance is not human verification. Intake remains DRAFT/CANCELLED; submission, verification, activation, allocations, ledger and balances remain unimplemented. Future financial transitions must re-enforce mandatory current-revision proof and pin its IDs/hashes atomically.

## Remaining policy gates

Confirm component allocation/rounding, partial/advance/excess payments, payment evidence and cash custody, duplicate namespaces, interest/penalty changes, schedule replacement, reversal roles, self-verification/independent approver, grace/cutoff dates, settlement discrepancies and closure evidence. Financial activation must fail closed when a required policy is absent; no default calculator may conceal missing requirements.
