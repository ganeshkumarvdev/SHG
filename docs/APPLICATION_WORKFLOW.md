# NammaSHG application workflow

This guide describes the implemented online release. Financial values are approved schedule and repayment records; they are not a certification of the lender's current outstanding principal or accrued interest. Email, SMS, offline financial entry and member self-service are outside this release.

## Staff and access

An organization-authorized Admin maintains users, dynamic roles, permission grants and group/geographical assignments. Role names alone grant nothing. The server checks every operation and record scope. A leader assigned to one group cannot read another group's records. Contact information requires a separate permission.

New users change their temporary password before entering the workspace. Deactivation and assignment revocation remove access. Assisted password reset requires an authorized Admin to reauthenticate; the short-lived reset token must be delivered privately. Browser sessions use secure HttpOnly cookies and CSRF protection.

## Initial setup

1. Create the geography hierarchy down to villages.
2. Create an SHG using a village, then activate it. Record its members and dated memberships. Preserve exit/rejoin history.
3. Create the bank and branch. Inactive bank/branch records remain available through **Include inactive** for administration.
4. Create staff and assign the required permissions and scopes. Use independent people for financial checks and final decisions.

## Register and activate a loan

1. An authorized staff member records the bank reference, sanctioned/disbursed amounts and source terms.
2. Capture the lender-supplied repayment schedule. Do not calculate or guess interest or allocation rules.
3. Admin selects the allocation mode. The implemented posting path uses bank-supported manual allocations; an automatic-mode selection does not create an interest/allocation engine.
4. Admin approves the exact current terms, schedule and allocation setting to activate the loan. Each loan needs its own approval; one SHG can hold several loans.

## Record, verify and approve repayment

```mermaid
flowchart TD
  A[Record payment draft] --> B[Upload receipt image or PDF]
  B --> C[Security scan: CLEAN]
  C --> D[Original recorder submits current revision]
  D --> E[Independent staff verifies]
  E -->|Correction required| A
  E -->|Rejected| R[Retain history; no posting]
  E -->|Verified| F[Prepare bank-supported allocation plan]
  F --> G[Independent authorized Admin final decision]
  G -->|Approved| H[Atomic ledger posting and allocations]
  G -->|Return or reject| R
  H --> I[Due and report calculations use net approved entries]
```

An authorized Admin, leader or assistant can participate according to explicit permissions and scope. The final financial approval is Admin-only. The verifier must be independent of payment contributors; the final approver must also be independent of the recorder, editors, verifier and allocation preparer. Use separate accounts for real staff, not shared credentials.

Receipts accept PNG, JPEG or PDF up to 10 MB. Image receipts preview inside the application. PDF evidence is available through a protected download for review in the device's PDF reader; the application does not embed a PDF plugin. Uploading and passing antivirus scanning do not verify a payment. Proof must belong to the current draft revision. Corrections retain history and require current proof. Only the original recorder submits. A draft, receipt, verification or allocation plan alone never changes the official ledger.

Partial approved allocations reduce the relevant installment by the allocated amount. Unapplied receipts are shown separately and do not clear scheduled dues. A missed-payment observation belongs in follow-ups; the installment remains due until approved allocations settle it. Overdue means an unpaid approved installment with a past due date.

## Corrections after approval

Approved records are immutable. Request a full reversal with bank evidence, scan the evidence and obtain a second independent Admin decision. Approval creates compensating entries and restores the corresponding scheduled dues; the original posting remains visible. A corrected replacement payment must complete the normal intake and approval flow. Partial reversals and closed-loan reopening are outside the implemented flow.

## Bank reconciliation

An authorized Admin previews and imports the supported normalized CSV statement. Another authorized Admin matches bank transactions to internal payment/reversal events. Matching and unlinking retain history and never post money. Resolve unmatched events and explain date differences. A zero payment-movement difference does not certify the bank's principal balance.

Required CSV columns: `transaction_id,booking_date,value_date,kind,amount,currency,reference`. Supported kinds are `PAYMENT` and `PAYMENT_REVERSAL`; currency is INR. The import limit is 2 MB and 2,000 data rows.

## Follow-ups, reminders and reports

Record contact attempts, missing-payment observations, assignments and revisions in follow-ups. These do not alter dues. In-app reminders require loan policy configuration and explicit recipient enrollment for scheduled delivery. Recipients can read their inbox; authorized staff can inspect delivery attempts. Email and SMS are deferred.

Scoped dashboards and reports distinguish scheduled unpaid amounts, approved receipts, reversals, net allocations and unapplied funds. CSV exports require export permission and are audited. Do not interpret these figures as bank-certified balances.

## Close a loan

1. Check eligibility: no scheduled unpaid amount, unapplied funds, pending financial intake/reversal or unmatched reconciliation events. A completed verification or final-Admin rejection is terminal, remains in history and does not count as pending intake. Returned-for-correction claims still block closure.
2. Request closure against the current loan version and retain the bank's zero-balance reference/date.
3. Upload and scan the bank closure letter.
4. A different authorized staff member verifies the evidence and bank settlement/charges/reconciliation confirmations.
5. An independent authorized Admin gives the final decision.

Closure changes the loan status and retains its evidence and decisions. It posts no money and leaves the SHG and its other loans active. Closed loans reject new repayment intake. Discounts, write-offs and partial settlements require separately agreed rules.

## Web and mobile use

Use HTTPS. The Angular application supports English/Tamil and light/dark preferences on desktop and mobile layouts. The PWA caches public application assets; financial API data and commands are not cached or queued for offline use. A trusted HTTPS certificate is necessary for normal installation on real devices. The local self-signed certificate requires a development browser exception.
