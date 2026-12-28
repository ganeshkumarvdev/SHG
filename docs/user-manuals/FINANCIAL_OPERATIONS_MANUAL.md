# Financial operations manual

For authorized Admins, recorders, allocation preparers and independent reviewers. Read the [common guide](COMMON_USER_MANUAL.md) for navigation and Review/Confirm. Every step is conditional on current permissions, group scope, status and source versions. Use the bank's actual documents; this guide supplies no interest or repayment-priority formula.

## 1. Know what changes the ledger

| Event | Official effect |
| --- | --- |
| Loan terms/schedule captured or loan activated | Establishes approved loan context; not a repayment posting |
| Payment draft, uploaded receipt or CLEAN security scan | None |
| Payment submitted or independently VERIFIED | None |
| Allocation preview or prepared plan | None; does not reserve an installment |
| Independent final Admin APPROVED decision | Posts the approved receipt and exact allocations atomically |
| Final rejection / return for correction | No payment posting |
| Approved full reversal | Appends compensation and restores the affected net scheduled dues |
| Statement import / match / unlink | No money posting or balance adjustment |
| Follow-up / reminder / loan closure | No money posting |

Independence is required between maker/contributors, verifier and final Admin. An allocation preparer cannot be the final approver for that draft, even if a later preparer replaces the plan. One authorized recorder may also prepare a plan after independent verification when granted that capability; this does not permit self-verification or final self-approval.

## 2. Register a bank loan

**Before:** correct SHG, bank and branch exist; lender identity and source terms are available; the operator has loan-creation scope. A group can hold multiple loans, but each needs separate registration and activation.

1. Open **Groups → Open the SHG → Loans → Register loan**, or use **Loans → Register loan** and explicitly choose the correct group.
2. Select **Group**, **Bank** and **Branch**. Verify that a similarly named branch is not selected by mistake.
3. Enter a bank-supported **Loan registration reference** (maximum 80 characters).
4. Enter **Effective from**, **Sanctioned amount**, **Disbursed amount**, **Sanction date**, **Bank tenure**, **Bank repayment frequency** and **Bank source reference**.
5. Add actual **Disbursement date**, **Account reference**, installment amount, bank interest-rate facts/basis/method and first/final due dates where available. Sanction and disbursement are separate facts; do not copy sanction into disbursement just to fill the form.
6. An authorized Admin may see **Allocation mode** during registration. Otherwise leave settings selection to Admin. Do not choose AUTOMATIC expecting the app to calculate interest or distribute payments.
7. Enter a reason, review all amounts/references and confirm.
8. Open the saved loan and verify its DRAFT status, current terms, group, branch and reference.

Expected result: a draft loan with retained bank terms, not an active repayment account. Use **Revise bank terms** only while the loan is DRAFT. A revision retains previous facts; it is not an edit to an approved source. Changing terms means the corresponding schedule must be checked/captured against the latest terms before activation.

## 3. Capture the bank schedule

**Before:** the loan is DRAFT, its latest terms exist and the bank's schedule is available.

1. Open the loan's **Schedules** link and choose **Capture bank schedule**.
2. Select the exact **Terms version**, enter the schedule's **Effective from** and **Bank source reference**, and use the loan's latest **Record version**.
3. Under **Bank installments**, use **Add row** for each supplied installment.
4. Enter each **Installment number**, **Due date** and **Total**. Enter principal, interest and charges only when the bank supplies those component facts. If supplied, they must agree with the total; do not invent a component split.
5. Remove unintended blank rows using **Remove row**. Check numbering, dates and totals against the bank source.
6. Review and confirm. Retain the returned schedule version/revision.
7. Open the schedule's **Installments** link to check the complete saved list, including later pages.

Expected result: a retained bank schedule. A newly captured schedule still needs Admin activation with the correct terms/settings. If you capture another schedule version before approval, ensure activation uses the latest matching source; an old selection is not silently updated.

## 4. Admin selection and loan activation

**Operator:** an Admin with organization-level loan approval authority.

1. Open the DRAFT loan and select **Select allocation mode**.
2. Select **MANUAL**, use the current loan version and state the bank-supported reason. Review and confirm.
3. Reopen the loan because settings selection increments its version.
4. Select **Activate loan**.
5. Select the matching current **Bank terms version**, **Schedule version** and **Allocation setting**. Use the fresh **Record version** and a review reason.
6. Review and confirm; inspect **Activation decision** and check status ACTIVE.

AUTOMATIC currently records an intent whose rules are unconfirmed and cannot activate the operational allocation workflow. Do not treat that selection as an implemented calculation engine. A bank/branch must be active and all activation prerequisites must pass. Loan activation is separate from group activation and has no repayment-ledger effect.

## 5. Record a payment draft

**Operator:** a permitted recorder, such as Admin, SHG Leader or Assistant with the required grant. **Before:** correct active, approved loan and actual payment facts are available.

1. From the loan open **Payments → Record payment**, or select **Payments → Record payment** and explicitly choose its **Loan**.
2. Enter **Payment date**, positive **Amount** and **Payment mode** from the actual source. Add available bank reference, receipt number and remarks.
3. State a reason, review the loan identity and amount, then confirm.
4. Open the saved draft. Check **current revision**, **Record version**, amount, reference, creator and status.

Expected result: DRAFT; official dues are unchanged. A bank reference or a picture alone is not a posting. Do not make a second draft because a first save was slow; check current records/history first.

## 6. Mandatory receipt upload, scan and submission

**Operator:** the authorized original recorder for the intake/submission workflow. **Evidence:** actual JPEG, PNG or PDF, up to 10 MB each.

1. Open the draft's **Receipt files** link.
2. Select **Upload receipt**, use the current draft **Record version**, choose the file, enter a reason and confirm.
3. Open the uploaded file. Its initial status is QUARANTINED.
4. Select **Scan receipt**, complete its review/confirmation and wait for the result.
5. Confirm status **CLEAN**. View/download the actual file and confirm it is legible, complete and belongs to the correct payment.
6. Return to the payment draft and refresh/reopen it.
7. Select **Submit payment**, choose the CLEAN receipt file(s) for the current draft revision, use the fresh record version, enter a reason and confirm.
8. Inspect **Submission history** and confirm SUBMITTED.

If scanning is unavailable, fails or returns REJECTED, stop. On the current staging host, scanning may intentionally be unavailable. Admin/deployment support must configure the scanner; do not rename a file or select an old proof to get around the gate. CLEAN proves only that the security scan passed, not that the bank payment is genuine.

Editing facts invalidates the earlier proof's suitability for the new revision. Upload and scan new current-revision evidence before resubmission, even if an old file still appears CLEAN in history. Only the original recorder submits; another editor's correction does not transfer recorder ownership.

## 7. Correct or cancel before approval

For a DRAFT or RETURNED_FOR_CORRECTION payment, an authorized recorder/editor can use **Correct payment**. Check the prefilled existing facts, correct only the intended values, use the current record version and state the reason. Confirm and verify the new retained revision. Repeat the current-proof upload/scan/submission procedure.

The original recorder can use **Cancel draft** for an abandoned draft/returned intake when allowed. Cancellation is retained and posts no money. It does not reverse an approved payment.

A terminal REJECTED claim is not reopened by editing it. If a genuine corrected claim must be raised, use the organization's authorized new-intake process, retain a clear reference to the earlier rejection and inspect duplicate candidates/history. Do not invent a new bank identity to hide a duplicate.

## 8. Independent verification

**Operator:** an authorized verifier who did not contribute to the payment facts/submission.

1. Open **Verification**, filter to SUBMITTED if needed and open the correct submission.
2. Compare loan, SHG, amount, payment date, bank/receipt references, current revision and source documents.
3. Follow **Receipt files** and inspect the CLEAN proof. For a PDF, download it and review it in a PDF reader.
4. Return to the submission and choose **Review payment**.
5. Choose the appropriate decision, keep the current record version and enter a specific reason:

| Decision | When to use it / result |
| --- | --- |
| VERIFIED | Actual facts and evidence were checked; the claim moves to allocation/final review, with no ledger posting yet. |
| RETURNED_FOR_CORRECTION | A correctable issue requires the recorder's revision/new proof and resubmission. Describe the defect clearly. |
| REJECTED | The claim should end without posting. Record the actual reason; this is a terminal rejection. |

6. Review and confirm. Verify the resulting status/history.

A missing review button or SELF_REVIEW_DENIED message can be correct behavior. Admin cannot waive independence. Final rejection may require an additional rejection permission even when verification is permitted.

## 9. Prepare a manual allocation plan

**Before:** the current submission is VERIFIED; the loan has an Admin-approved MANUAL setting; proof is current and CLEAN; bank-supported allocations are known. **Operator:** a permitted preparer who will not give final approval for this draft.

1. From the verified submission follow **Allocation plans**.
2. Open **Preview allocation**.
3. Use the refreshed **Current draft version** after verification. Use **Current plan revision = 0** for the first plan, or the latest existing revision when replacing it.
4. Under **Installment allocations**, add rows, choose exact approved installments and enter the bank-supported amount for each.
5. Enter **Unapplied amount** (`0.00` if none), actual **Bank allocation source reference**, **Reason**, and **Advance payment requested** only where supported by bank evidence.
6. Review/confirm the preview and read all validation results. A preview neither reserves an installment nor posts money.
7. Close the preview, select **Prepare allocation plan**, enter/check the same current source values and confirm.
8. Inspect **Plan detail** and retain its plan ID and returned revision.

The sum of installment allocations plus unapplied amount must exactly equal the receipt amount. Use the bank's component/allocation instructions; there is no assumed oldest-first or principal/interest priority. A partial payment may allocate less than a complete installment, within the remaining approved amount. Concurrent approvals can change what remains; a plan does not reserve it.

If money cannot currently be allocated, its approved unapplied portion remains separate. This release does not provide a refund, write-off or later credit-disposition workflow. Escalate that situation instead of forcing the excess into a settled installment.

## 10. Final Admin payment decision

**Operator:** a separately authorized organization Admin who is not the creator, submitter, facts editor, current verifier or any retained allocation preparer for this draft.

1. Open **Final approvals**, then open the VERIFIED claim.
2. Review its actual receipt, verification, current facts and the exact prepared plan.
3. Choose **Final Admin decision**.
4. For APPROVED, select the plan, use its actual **Current plan revision** and the refreshed **Current draft version**.
5. Select **Bank allocation confirmed** only after checking the bank support. Select **Advance allocation approved** only when the plan requests an advance and bank evidence justifies it; do not tick every box simply to save.
6. Enter a decision reason, review and confirm once.
7. Inspect the final decision and **Posted ledger**; check the loan's **Financial summary** and **Installment balances**.

Expected APPROVED result: official posting and exact allocations commit together. A validation/audit/locking failure must not be treated as a successful payment; inspect the saved state before retrying.

The Admin may instead choose RETURNED_FOR_CORRECTION or REJECTED. These do not post a payment. A return/rejection can be made without inventing an allocation plan; use a plan revision of `0` when no plan exists and the form requires a revision. The Admin must still meet the applicable decision permissions and independence rules. No one can bypass a failed review by closing/reopening the dialog or changing their role name.

## 11. Read dues, partial payments and overdue figures

From the loan open **Financial summary** and **Installment balances**. Read each amount by its label:

| Figure | Meaning |
| --- | --- |
| Scheduled total | Total from the approved bank schedule. |
| Gross/posted receipts | Original approved receipt postings, before reversals. |
| Reversed receipts | Amount fully compensated by approved reversals. |
| Net receipts | Gross receipts less approved reversals. |
| Applied amount | Net approved amounts allocated to installments. |
| Unapplied amount | Approved receipt funds not clearing an installment. |
| Scheduled unpaid | Approved schedule less net approved installment applications. |
| Overdue scheduled | Unpaid approved amounts with a due date before the as-of business date. |

Example only: a scheduled installment of `400.00` with an approved application of `150.00` has `250.00` scheduled unpaid. A draft for another `250.00` does not clear it. These are schedule calculations, not an interest/accrual or bank-principal calculation.

## 12. Full reversal after approval

Approved sources and ledger entries cannot be silently edited/deleted. A full reversal requires retained bank support and a different Admin's decision. Partial reversal and reopening closed loans are not implemented.

1. Open the approved submission's **Posted ledger** and verify its original batch ID, amount, allocations and effective status.
2. An authorized Admin selects **Request full reversal**. Enter the actual **Original ledger batch ID**, current reversal revision (`0` for the first request), **Bank reversal reference** and reason. Confirm.
3. Open **Reversal requests**, select that request and follow **Reversal evidence**.
4. Use **Upload bank evidence** for the current request revision, then **Scan evidence**. Verify CLEAN and inspect/download the actual bank evidence.
5. A different authorized Admin opens the request and chooses **Decide reversal**.
6. Select APPROVED or REJECTED, choose the CLEAN reversal proof, confirm the actual bank reversal only when verified, use the current request revision and provide a reason.
7. On approval inspect **Reversal ledger** and refreshed installment/summary figures. Original entries remain visible; compensation restores net dues.

A rejection posts no compensation. A corrected replacement payment must complete the normal intake, verification, planning and final approval workflow. Do not reuse an old approval to post replacement facts.

## 13. Import and reconcile bank payments

**Operators:** authorized organization-side reconciliation staff; a canonical transaction's original importer cannot match it. The required loan/payment/reconciliation viewing permissions must also cover the loan.

### Import

1. Open the loan's **Bank reconciliation**.
2. Select **Download CSV template**. This template is the application's normalized exchange format, not an arbitrary lender export.
3. Prepare a UTF-8 CSV with this exact header/order:

```csv
transaction_id,booking_date,value_date,kind,amount,currency,reference
```

4. Use stable bank transaction identities, ISO dates (`YYYY-MM-DD`), positive plain decimal amounts and `INR`. Kinds are only `PAYMENT` or `PAYMENT_REVERSAL`, with positive amounts in either case.
5. Choose **Preview statement** and complete **Bank statement CSV**, **Period from/to**, current import revision (`0` before the first import), **Statement reference**, bank identity confirmation and reason.
6. Review the preview's import eligibility, new/duplicate counts and conflicts. Correct the source using bank facts if needed; do not change identities just to avoid a conflict.
7. If eligible, use **Import statement** with the checked current values. Inspect retained import metadata and **Statement rows**.

Limit: 2 MiB, 2,000 data records. Booking dates must fit the declared period. Preserve value dates even where different. Bank-native PDF/Excel files, disbursements, interest and fee rows are not supported by this importer; obtain a reviewed mapping rather than guessing their direction or dropping unexplained facts.

### Independent matching

1. A different authorized operator opens **Bank transactions** and selects the transaction.
2. Check its loan, kind, amount/currency, stable ID, bank dates/reference and import provenance.
3. Select **Match bank transaction**, choose the exact **Internal event**, use the current match revision, confirm checked bank evidence and give a reason.
4. Review/confirm and inspect **Match history**.

Each bank movement matches one exact posted event. A PAYMENT uses the original payment event; PAYMENT_REVERSAL uses the compensation event. Matching does not automatically approve a pending payment. Split, partial or aggregated matching is not implemented; leave unexplained discrepancies unmatched and escalate them.

To withdraw a wrong match, open **Match history → Open → Unlink match**, use its current revision/reason and confirm. History remains; a new match is a new revision and still needs an eligible independent matcher. No financial entry is deleted or changed.

### Check reconciliation

Open **Reconciliation summary**, enter the required from/to dates and select **Apply filters**. Inspect bank/internal counts, unmatched items, timing differences and period movement difference. Open **Unmatched internal events** with the relevant period to investigate missing associations.

Reconciliation for one period does not prove every event over the loan's full life is matched. Zero movement difference does not certify bank principal or zero external debt; the application continues to identify that limitation. Reimporting a transaction does not erase its original importer or permit self-matching.

## 14. Loan closure

**Before:** the actual bank supports full settlement/closure, all required charges are settled and source evidence is available. There is no discount, write-off or partial-settlement calculation in this workflow.

1. Open the loan's **Loan closure → Check eligibility**. Review all blockers and the current loan version.
2. Resolve scheduled unpaid amounts, unapplied funds, pending drafts/corrections/reviews/reversals, missing bank statement source and unmatched bank/internal events. A consistently terminal rejected claim remains in history but is not pending intake.
3. The authorized requester selects **Request closure**. Use the latest request revision (`0` for the first), eligibility's current **Loan version**, the real bank closure reference/date, bank outstanding amount `0.00` and reason.
4. Open the request's **Bank closure evidence**. Upload the actual zero-balance/closure letter for that request revision, then scan it and verify CLEAN.
5. A different authorized verifier opens the REQUESTED closure and chooses **Verify closure**. Review the proof, select it, choose VERIFIED or REJECTED, and confirm bank zero balance, charges and reconciliation only when supported.
6. An independent authorized Admin who is neither requester nor verifier selects **Final Admin closure decision** for the VERIFIED request. Check the current revision and actual confirmations, then approve/reject with a reason.
7. Confirm the loan status CLOSED and inspect the retained closure decision/evidence. Check that its SHG/other loans remain independently active where appropriate.

Bank closure dates cannot be future dates or precede the relevant recorded bank/payment dates. If financial or reconciliation facts change while a request is pending, source checks can reject approval; refresh and use the authorized rejection/new-request process rather than overriding versions or reusing old evidence.

Closure posts no money. New payment intake and closed-loan reconciliation changes are blocked; historical reads remain. After closure, an eligibility check may correctly report that the loan is no longer active/settled. Group closure and closed-loan reopening are separate, unimplemented workflows.

## 15. Handover when a workflow cannot proceed

Leave the item in its actual state and give Admin its group/loan/submission/request ID, current status and non-secret error message. Explain missing evidence, an unavailable scanner/independent reviewer, changed versions, unsupported statement formats or unexplained bank differences. Do not record a fabricated payment, select an unrelated file, guess a bank allocation or alter a reference to make the screen accept it.
