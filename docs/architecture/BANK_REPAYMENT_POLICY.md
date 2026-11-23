# Bank repayment policy decisions — 2026-11-23

Status: selected application policy. V10 implements [manual allocation preparation](../../backend/ALLOCATION_PLANS.md), V11 [Admin final decisions/posting](../../backend/PAYMENT_POSTING.md), V12 [full reversals/net projections](../../backend/PAYMENT_REVERSALS.md), and V13 [normalized bank-payment matching](../../backend/BANK_RECONCILIATION.md). Full bank-balance certification/native adapters, partial reversal, unapplied-money disposition and automatic allocation remain pending. Projections do not claim bank-confirmed principal balances. No interest calculation or lender contract term is invented here.

## Authority and precedence

The client has replaced the earlier approval eligibility rule: **Admin alone gives final payment approval**. Admin, assigned SHG Leader and Assistant may independently verify and prepare allocations with explicit permissions covering the loan's group. Intake amount entry/correction remains Admin/Leader authority as previously confirmed.

Applicable requirements and the actual loan agreement, bank schedule, bank receipts and statement govern the lender's allocation. Product names or a generic bank template cannot establish a particular loan's contractual priority. Admin records the source reference, applicable loan/product, effective date and a retained policy version before enabling automation. A conflicting or missing source keeps that loan on manual review; choosing AUTOMATIC in V9 is still intent only.

## Selected application behavior

| Area | Selected behavior for implementation |
|---|---|
| Installment selection | Offer oldest unpaid due installment first, ordered by due date then installment number, only when consistent with the loan's documented lender policy. An explicit bank allocation overrides this suggestion through retained review, never silent reassignment. |
| Component allocation | Follow the loan-specific bank order and bank-stated amounts. Do not assume interest-first, charges-first, principal-first or proportional allocation. Unknown component order blocks component automation. A schedule containing only totals must not acquire invented principal/interest splits. |
| Partial payments | Accept partial-payment evidence; after final approval, reduce only the actually allocated amount. The remainder stays due and, if past its due date, overdue. Capturing a partial payment does not assert that the bank accepted a settlement or waived charges. |
| Excess payments | Retain excess as separately tracked unapplied money pending bank confirmation. Do not reduce loan principal, clear future installments, transfer to another loan, or calculate interest savings automatically. Allocation plus unapplied amount must equal the approved receipt exactly. |
| Advance payment / prepayment | Require bank-supported treatment and explicit Admin approval. Future-installment payment and principal prepayment are different instructions; neither follows automatically from an excess receipt. Revised schedules come from retained bank evidence. |
| Money and rounding | Use exact INR amounts with two decimal places, BigDecimal and NUMERIC. Do not silently round source data or calculate interest. Reject unsupported precision for correction and preserve original evidence. |
| Due / overdue | A positive unpaid scheduled amount is DUE on its due date and OVERDUE after that business date, subject to an explicitly recorded applicable grace policy. No invented grace period, holiday extension or automatic fee. Reporting delinquency is separate from charging a penalty. |
| Missing payment | Record an auditable follow-up/check event; leave the amount due. No zero payment, synthetic receipt or paid status. |
| Official balance | Only final Admin-approved, posted allocations affect official applied amounts. Submitted, verified, rejected or returned claims do not. Distinguish scheduled unpaid totals, outstanding principal and unapplied money; do not label one as another or as the bank-confirmed balance. |
| Duplicate prevention | Actor/operation idempotency and unique posting per approved source prevent repeated posting. Similar amount/date/reference/proof is a review signal, not automatic proof of a duplicate. Retain the resolution. |
| Multiple loans | Allocate within the receipt's identified loan and approved schedule. Never move money between SHG loans implicitly. Each loan keeps its own source, policy, approval and reconciliation history. |

Oldest-due-first, unapplied holding and the due-state definitions above are application design choices, not statements that RBI mandates this repayment order. Automation needs an Admin-attested match to the actual lender terms. Unapplied money is an internal reconciliation category, not an assertion that the bank maintains a suspense account or has deferred interest accrual.

## Review, final approval and correction

Default separation selected here: the final Admin approver is different from the verifier and from every payment contributor. A contributor includes the original author, submitter and anyone who edited retained facts or prepared/changed the allocation. If Admin entered or verified the payment, another eligible Admin must approve. Lack of another eligible person leaves the claim pending; role changes or retries cannot bypass independence.

In the future posting implementation, require organization-level `REPAYMENT_APPROVE` for Admin-side authority **and** effective loan-group visibility, then recheck current permissions, exact verified facts, clean receipt pins, current approved bank schedule, allocation policy version and available installment balances under locks. No role name alone grants authority. Group-only approval grants must not create final approval authority. No permission grants are made by this document.

Admin rejection or return needs a retained reason. Correction creates new immutable facts/allocation revisions, new relevant evidence and renewed independent verification. Final approval, allocations, balanced financial entries, source status, audit and idempotency result must commit together. Approval must fail without posting rather than create a misleading approved-but-unposted payment.

Reversals use a linked compensating transaction with reason and evidence; never update or delete the approved original. An authorized Admin proposes a reversal and a different eligible Admin approves it. Restore amounts from the exact original allocations under concurrency protection, retain both histories and reconcile with bank evidence. A reversal request alone has no balance effect.

## Banking and microfinance source limits

RBI's microfinance FAQ explains product/entity applicability; the system must not classify every SHG bank loan as an individual microfinance loan. For loans within the applicable framework, it describes disclosed charges, no microfinance prepayment penalty and delayed-payment penalties restricted to overdue amounts. These points do not establish an interest formula or a universal payment allocation priority. [RBI microfinance FAQ, applicability and questions 14–15](https://www.rbi.org.in/Scripts/FAQDisplay.aspx?Id=147).

A bank's own product agreement is relevant evidence of its contractual appropriation provisions, not a universal SHG rule. For example, HDFC's published housing agreement contains an appropriation clause; its housing-product terms must not be copied onto this system's SHG loans. [HDFC housing loan agreement](https://homeloans.hdfc.bank.in/content/dam/housingdevelopmentfinancecorp/documents/checklist/download-forms/HDFC-Bank-Home-Loan-Agreement.pdf).

Research checked 2026-11-23. Confirm applicable lender/product documents at policy activation and retain their provenance. This monitoring system records lender obligations and payments; it does not originate a new lender pricing policy.

## Implementation sequence

1. Retain explicit bank-backed allocation policy versions and sources without rewriting V9 settings or existing approvals.
2. Add non-posting manual allocation preparation and previews with exact reconciliation and provenance.
3. Add independent Admin-only final approval and atomic ledger posting; enforce authority and contributor independence in service and database.
4. Add unapplied-money handling, due projections and bank statement reconciliation.
5. Add dual-controlled compensating reversals and closure checks.
6. Enable automatic proposals per loan only after policy sources and calculation cases are validated. Automatic proposal is never automatic final approval.
