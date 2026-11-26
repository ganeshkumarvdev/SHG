V16 extends this V15 contract with scheduled delivery and payment-review notifications. See [SCHEDULED_REMINDERS.md](SCHEDULED_REMINDERS.md); the V15 remaining-work list below is historical where superseded.

# In-app installment reminders

V15 implements explicit, audited delivery of installment reminders. Upcoming, due and overdue notices use the Admin-approved schedule for an ACTIVE loan, less net effective approved allocations. Zero or fully paid installments are excluded. Reversals can restore unpaid amounts. No interest, fees, penalty, delinquency classification or bank balance is calculated. No payment, allocation or ledger row is written.

Delivery starts only after a policy is configured. No default frequency or quiet-hour policy is imposed. Configuration and delivery require organization-scoped `REMINDER_SEND` plus current group-scoped `LOAN_VIEW` and `REPAYMENT_VIEW`. Role names do not bypass permissions; the permission is not automatically granted. Recipients must be active, have completed initial password setup and hold both view permissions for the loan's group. Recipients need not hold `REMINDER_SEND`.

| Method | API | Purpose |
|---|---|---|
| POST | `/api/v1/loans/{loan}/reminder-policies` | Append policy revision |
| GET | `/api/v1/loans/{loan}/reminder-policy` | Current policy; unconfigured returns 409 |
| POST | `/api/v1/loans/{loan}/reminder-runs` | Deliver to one explicitly selected eligible recipient |
| GET | `/api/v1/loans/{loan}/reminder-runs` | Paged run history for authorized managers |
| GET | `/api/v1/notifications?unreadOnly=false` | Personal inbox, filtered by current loan/group access |
| POST | `/api/v1/notifications/{id}/read` | Retained recipient-only read acknowledgement |
| GET | `/api/v1/dashboard/notification-summary` | Count currently visible unread delivery snapshots |

All commands require session authentication, CSRF and `Idempotency-Key`. Pages default to 20, maximum 100. Policy body: `expectedRevision` (0 initially), `enabled`, `intervalHours` (1–8760), `upcomingDays` (0–365), optional `quietStart`/`quietEnd` (`HH:mm`, both or neither), `reason`. Quiet windows include start and exclude end, support midnight crossing, use configured `shg.business-zone` (default Asia/Kolkata), and reject equal endpoints. Zero upcoming days includes only due/overdue installments. Policy revisions are retained; stale versions return 409.

Run body: `expectedPolicyRevision`, `recipientId`, `reason`. A fresh run rechecks current policy/recipient access and records DELIVERED, DISABLED, QUIET_HOURS or NO_ELIGIBLE_ITEMS. The repeat interval is per recipient/installment across reminder kinds and policy revisions, based on the currently selected interval. A notice becomes eligible again exactly at the interval boundary; acknowledgement does not reset the interval. A changed policy does not erase delivery history. Runs exceeding 1000 eligible installment candidates fail explicitly rather than silently truncating. Existing authorization-policy locking serializes privileged writes, protecting concurrent repeat delivery. A retry with the same key returns the original result after fresh caller/resource authorization, without another delivery.

Notifications retain kind, due date and unpaid amount **at delivery**, not live financial status. The `unpaidAmountAtDelivery` field is a decimal string. After a payment, old notices remain historical; consult financial summary/installment APIs for current dues. The dashboard count is explicitly labelled `UNREAD_DELIVERY_SNAPSHOTS_WITH_CURRENT_SCOPE`; it is not a live arrears dashboard. Opening or acknowledging a notice requires current recipient ownership and effective financial view scope. Removing access hides retained notices and prevents acknowledgement; restoring access may reveal historical notices again.

Policies, runs, notices and acknowledgements are append-only. Database relationships bind notices to the run's loan/recipient and same-loan installment, and acknowledgements to the recipient. Each command's records, audit and idempotency result commit atomically. Failed audit rolls back delivery. These operational tables contain sensitive loan information; no public download API is provided.

Not yet implemented: unattended scheduled workers, configurable escalation rules, follow-up-date notifications, verification/approval/correction/closure reminders, consolidated operational dashboards, notification retention expiry and SMS/WhatsApp. Delivery is an explicit authorized operation in this increment. Policy/history records do not claim a complete BRD notification engine. Global business timezone changes require an operational review because timing interpretation follows current configuration.
