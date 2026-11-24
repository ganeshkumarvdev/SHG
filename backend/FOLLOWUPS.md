# Loan follow-up records

Implements BRD 13.2 for loan-linked group contacts. Group identity comes from the loan; clients cannot supply another group. These are completed-contact observations, not a task scheduler or collection policy.

All routes require a current session and effective `FOLLOWUP_RECORD` plus `LOAN_VIEW` permissions covering the loan's group. Admin, Leader, Assistant, CO and CRP access is configured through permissions and assignments; role names confer no bypass. No permissions are automatically granted. Reading contact remarks requires both capabilities too. Assigned staff must currently be active, have completed initial password change, and hold both capabilities covering the same group. Historical assignment is retained when later access expires; new corrections recheck the assignee.

| Method | Route under `/api/v1/loans/{loan}/followups` | Purpose |
|---|---|---|
| POST | root | Record completed contact, `expectedRevision: 0` |
| POST | `/{id}/revisions` | Append correction using latest `expectedRevision` |
| GET | root | Latest revision per contact, paged |
| GET | `/{id}/revisions` | Complete retained history, paged |

POST requires CSRF and `Idempotency-Key`. Body fields: `assignedUserId`, `followupDate`, `method`, `outcome`, `remarks`, optional `nextFollowupDate`, `noPaymentReported`, `reason`, `expectedRevision`. Follow-up date cannot be in the future in the configured business timezone; next date must be later than contact date. Method/outcome are bounded descriptive text; no unapproved escalation, promise, waiver or interest categories are imposed. Page size defaults to 20, maximum 100.

V14 stores immutable revisions, foreign keys, indexes, same-loan/group checks and sequential revisions. Existing authorization policy locking serializes privileged writes; loan locking and a composite primary key protect revisions. Each successful command appends audit and idempotency data in the same transaction. Audit failure rolls back the contact. No update/delete API exists; database triggers reject mutation.

`noPaymentReported` records what staff observed. It never creates a repayment, changes approval, clears an installment, adjusts money, marks a loan delinquent or overrides computed dues. Reports of payment must use the existing evidence, verification and Admin approval workflow. Contact text may contain personal information: enter only necessary factual notes and treat it as restricted data. Audit change metadata excludes contact text; the user-supplied audit reason should also avoid personal details.

Remaining: independent group-only activities, prospective staff task queues, reminders, configurable escalation/quiet hours, in-app notifications and dashboards. No SMS or WhatsApp sends occur. A next-contact date is an observation field, not an automatically delivered notification.
