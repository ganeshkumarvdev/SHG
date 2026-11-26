# Operational dashboard and loan/payment reports

V17 adds read-only reporting views and scoped APIs. It does not post money, approve payments, change allocations, close loans or certify a bank balance. Existing ledger and approved-schedule projections remain the financial source.

| Method | API | Purpose |
|---|---|---|
| GET | `/api/v1/dashboard/operations` | Group/loan metrics and current payment-workflow counts |
| GET | `/api/v1/reports/loans` | Paged loan portfolio, including draft loans |
| GET | `/api/v1/reports/payments` | Paged retained submission history with effective status |
| POST | `/api/v1/reports/loans/exports` | Audited UTF-8 CSV download |
| POST | `/api/v1/reports/payments/exports` | Audited UTF-8 CSV download |

## Authorization and isolation

Every result requires effective `REPORT_VIEW`, `GROUP_VIEW`, `LOAN_VIEW` and `REPAYMENT_VIEW` covering the **same group**. No role-name bypass or automatic permission grant is introduced. A caller without an effective report capability receives 403. A capability assigned elsewhere cannot expand access; groups outside the complete permission intersection produce no rows. Scope filtering precedes aggregation, total counts, ordering, pagination and export limits. Requesting an unknown or inaccessible group/geography returns the same empty result shape.

Exports additionally intersect effective `REPORT_EXPORT` with those permissions per group. Merely having export permission on a different group cannot export readable groups elsewhere. Each request rechecks current account activation, initial password completion, authorization version, role enablement and dated organization/group/geography assignments. Backend session authentication applies; export POSTs require CSRF. The exact HTTP routes are authenticated in the security allowlist; service/query checks enforce capability and scope.

The shared authorization-policy lock prevents privileged financial and permission changes while the report transaction runs, giving coherent totals across page/count queries. Transactions are not declared read-only because the lock and export audit must work. Exports hold this protection until auditing commits; audit failure returns an error rather than a file. No full account references, payment bank references, receipt files, contact details or user free-text remarks are selected by the reporting views.

## Filters and dates

All GET routes support `geographyId`, `groupId`, `assignedUserId`, `groupStatus`, `loanStatus`, `from`, `to`, `overdueOnly`. Report lists add `page` (default 0) and `size` (default 20, maximum 100). Payment lists additionally support `paymentStatus`: SUBMITTED, VERIFIED, RETURNED_FOR_CORRECTION, REJECTED, APPROVED or REVERSED. Enums are validated; UUIDs/dates are typed. Dates use `YYYY-MM-DD`, inclusive boundaries, valid historical/current dates, and an ordered range; one-sided ranges are allowed.

- Geography selects the unit and its descendants, supporting district/block/village filters without assuming fixed depth.
- Staff assignment filters apply currently active, enabled SHG_LEADER/CO/ASSISTANT/CRP role grants with effective explicit group/geography assignments. Organization-wide administrative viewing alone does not make someone operational staff for every group. This filter narrows results and grants no authority.
- Dashboard and loan-report dates select **loan registration dates** in `shg.business-zone` (default Asia/Kolkata).
- Payment-report dates select the **submitted revision's payment date**, not submission time, approval date, bank booking date or reversal posting date.
- Amounts and statuses always reflect current official state at request time. Date filters are cohort/activity filters, not historical balance reconstruction.
- Overdue means a positive unpaid approved installment with due date strictly before the current business date. Today is due, not overdue. `overdueOnly` filters loans by this current projection in either report.

With no loan-specific filter, dashboard group counts include every visible group, including groups with no loans. Applying loan status, registration dates or overdue-only narrows group counts to groups with at least one matching loan. Group/geography/staff filters always apply. Payment workflow counts cover matching loans and only each draft's latest submission; the dashboard does not claim the caller may personally decide every counted item. Decision endpoints enforce their independent-review rules.

## Financial meaning

Approved terms come from the pinned Admin approval, not a newer editable/latest captured version. Installment totals use the pinned approved schedule less `effective_repayment_allocations`, so partial payments and full reversals follow existing ledger projections. Unapplied receipts do not clear installments. Receipt metrics distinguish gross posted, reversed and net posted receipts. Disbursed/sanctioned figures are approved captured bank terms, not certified bank cash movements or a disbursement history.

Draft/unapproved loan rows have `approvedSchedule: false`, null approved monetary fields and `balanceBasis: NO_APPROVED_SCHEDULE`. Unknown official balances are not rendered as zero. Dashboard approved totals exclude these loans and disclose `loansWithoutApprovedSchedule`. Approved monetary aggregates use exact BigDecimal decimal strings and can exceed the per-transaction amount limit without binary-float conversion. The balance basis is `APPROVED_SCHEDULE_MINUS_NET_POSTED_ALLOCATIONS`; `bankBalanceCertified` is always false. These amounts are scheduled unpaid totals, not principal/interest decomposition or a bank settlement figure.

`nextUnpaidDueDate` is the earliest unpaid installment, including an overdue one. Payment rows show `submittedAmount`, which is not proof of official payment. `currentlyEffectivePosted` is true only for effective APPROVED status; a reversed row retains its original submission and amount, reports REVERSED and sets the flag false because linked compensation removes its current effect. It does not imply the original posting was deleted. Historical/superseded submissions remain visible with `currentSubmission: false`; do not sum submission amounts across workflow history as collections. Loan receipt totals are the official posted basis.

## Export contract

POST body: `{"filters": {}, "reason": "Monthly portfolio review"}`. Payment exports optionally add `paymentStatus`; it is rejected for loan exports. Filter field names match GET parameters. Exports return fixed attachment filenames, `text/csv; charset=UTF-8`, a UTF-8 BOM, `Cache-Control: no-store` and `X-Content-Type-Options: nosniff`. Every cell is quoted; embedded quotes/newlines are escaped and potential spreadsheet formula prefixes, including leading whitespace/control characters, are neutralized with an apostrophe. Stored business values are unchanged.

Each successful export appends `REPORT_EXPORTED` audit metadata (kind, row count, SHA-256 of exact file bytes, business date and caller reason) in the same transaction. Raw file contents and sensitive report cells are not copied into audit changes or cached on the server. Exports are fresh read operations, not idempotent financial commands: repeated requests generate a fresh snapshot and audit event; there is no `Idempotency-Key` requirement. Limits are 5000 rows and 8 MiB; oversized exports fail explicitly with 413 and require narrower filters. They are never silently truncated.

## Boundaries

The report module deliberately owns versioned, cross-domain **read projections**. Business writes stay in their original modules. Flyway V17 creates the three reviewed views; restricted runtime gets SELECT only, with no view DML grants. This increment provides a shared scoped operational API, not separate hard-coded Admin/Leader/Assistant authorization paths.

Remaining: installment-detail and member-list reports, follow-up/user-activity reports, monthly aggregates, closed-period historical balance reconstruction, live recent-activity feeds, consolidated reconciliation reports, bank-account-specific reporting, PDF/XLSX exports, and member self-service dashboards. Formal closure metrics cannot substitute for the unimplemented closure workflow. Production acceptance still needs representative-volume query/load validation and export retention/download handling in the future frontend. No Angular code or new export library is introduced.
