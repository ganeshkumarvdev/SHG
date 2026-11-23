# Client workflow clarifications — 2026-11-21

V13 update: [normalized bank-payment CSV import and independent matching](../../backend/BANK_RECONCILIATION.md) are implemented with immutable facts/overlap history, exact one-to-one event association, retained unlinks and unmatched/timing summaries. Reconciliation does not change money or mark bank balances certified. Native lender formats and opening/closing/principal balance review remain pending; earlier bank-import-pending notes are historical where superseded.

V12 update: [dual-Admin full reversals](../../backend/PAYMENT_REVERSALS.md) are implemented with mandatory clean supporting bank evidence, exact linked compensation, no original-record edits and net availability/dues. A second authorized Admin decides each request; pending/rejected requests have no effect. Original approval remains retained while read APIs report effective REVERSED state. Bank import/matching, partial reversal, credit disposition and closed-loan reopening remain pending.

V11 update (2026-11-23): [Admin-only final decisions and atomic posting](../../backend/PAYMENT_POSTING.md) are now implemented. An independent organization-authorized Admin approves the exact current bank-confirmed manual plan; official allocations, balanced receipt-control ledger, APPROVED status and audit commit together. Final return/correction and rejection remain non-posting. Unapplied amounts do not clear dues. Reversals, reconciliation, cross-claim duplicate tooling and unapplied disposition remain pending. Earlier implementation-boundary notes are historical where superseded.

Update 2026-11-23: [V10 manual allocation previews and immutable plans](../../backend/ALLOCATION_PLANS.md) are implemented for current VERIFIED payments on active approved MANUAL loans. Plans remain non-posting, preserve exact source/proof pins and have no balance effect. Admin-only final payment approval and official ledger remain pending.

Update 2026-11-22: V9 now implements Admin allocation selection at registration, explicit configuration of existing drafts, retained settings history and Admin loan approval/activation for MANUAL loans. AUTOMATIC intent is retained but activation remains gated on confirmed rules. See [the implemented V9 contract](../../backend/LOAN_APPROVAL.md). The earlier V8-only implementation boundary below is historical; payment allocation, final payment approval and ledger remain pending.

This addendum records direct client instructions after the original BRD. It distinguishes confirmed requirements from implemented features. It does not change the original BRD.

## Confirmed business requirements

- Admin and assigned SHG Leader enter payment amounts and can correct them. Corrections retain the prior facts, editor, timestamp and reason. Submitted facts must go through correction and review again; approved transactions require a separate audited reversal/correction workflow.
- A screenshot, PDF or payment receipt image is mandatory for a payment submission. An absent payment is not a zero-value payment and does not clear an installment's due state.
- Superseding clarification (2026-11-23): Admin, assigned SHG Leader and Assistant may verify; **Admin alone gives final payment approval**. The prior broader final-approver list is withdrawn. See the [selected bank repayment policy](BANK_REPAYMENT_POLICY.md) for delegated design choices and implementation boundaries.
- Admin, assigned SHG Leader and Assistant can manually select installments and allocation amounts. This latest clarification concerns allocation authority; it does not automatically grant Assistant permission to edit payment intake amounts.
- Admin chooses manual or automatic allocation for each loan when it is created. Automatic allocation is an explicit per-loan policy, never an implicit fallback when manual instructions are missing.
- One SHG can have multiple loans. Each loan needs Admin-side approval; approval of one loan does not approve another loan belonging to the same SHG.

## Implemented in V8

`REPAYMENT_MANAGE` plus `REPAYMENT_VIEW`, each effective for the target group, allows an authorized manager to correct another user's DRAFT or RETURNED_FOR_CORRECTION intake through the existing revision endpoint. Intended recipients are Admin and SHG Leader; role names never bypass authorization. Administrators must explicitly assign these permissions. No existing role receives an automatic grant.

The original creator remains unchanged. Every correction creates an immutable revision. Existing expected-version, idempotency, transaction and audit protections apply. Submission and evidence upload remain restricted to the original intake author in this increment; management permission alone does not transfer ownership.

The original author, submitter and every retained facts editor are payment contributors. Contributors cannot verify, return or reject that payment themselves. Both the service and PostgreSQL enforce this restriction. A different eligible person must perform the review.

## Planned implementation and remaining decisions

Final approval, official ledger posting, allocations, Admin-side loan approval/activation, no-payment check records and due projections are not implemented by this addendum or V8.

Before automatic allocation can post money, the client must define the automatic order, same-date tie breaking, principal/interest/charge priority, partial payments, excess payments, future installments, rounding and reversals. Do not assume oldest-due-first or invent interest formulas.

The next loan-policy increment should retain Admin-selected allocation mode and policy version at creation, require Admin approval of each loan's exact terms/schedule/policy, and allow multiple independently approved loans per group. Legacy loans need explicit Admin policy selection; migration must not silently choose a mode. Policy changes after approval require a separate versioned approval and must not reinterpret existing allocations.

Manual allocation must identify installments from the approved schedule for the same loan. Allocations must reconcile exactly to the payment amount under confirmed excess-payment rules. Automatic previews must show the configured policy and proposed allocations before final approval. Only final approval may atomically persist official allocations and ledger entries; verification alone never changes balances.

Under the client's delegated policy selection on 2026-11-23, use a different eligible Admin for final approval than the verifier or any payment/allocation contributor. Automatic allocation still requires a documented match to the actual loan's bank terms; selecting application defaults does not invent those terms. See [the selected policy](BANK_REPAYMENT_POLICY.md).
