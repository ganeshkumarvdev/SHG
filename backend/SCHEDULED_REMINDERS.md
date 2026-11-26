# Scheduled delivery and payment-review reminders

V16 adds explicit background enrolments and payment-workflow notices. It extends V15 without changing or deleting existing delivery snapshots. No financial state is written by either delivery path.

## Explicit enrolment

An organization-authorized `REMINDER_SEND` manager with current `LOAN_VIEW` and `REPAYMENT_VIEW` covering the loan can configure:

`POST /api/v1/loans/{loan}/reminder-schedules/{recipient}/{category}`

Categories are `INSTALLMENTS` and `PAYMENT_REVIEW`. Body: `expectedRevision` (0 initially), `enabled`, `policyRevision` (the current loan reminder policy), `pollMinutes` (1–1440), `reason`. Session, CSRF and `Idempotency-Key` are required. Every change appends an immutable enrolment revision. Reusing the key replays the saved result after fresh manager/resource authorization. Stale enrolment or policy revisions return 409. Enabling requires an active recipient with completed initial password setup and current loan/repayment view scope. Disabling does not require the recipient to remain eligible.

- `GET /api/v1/loans/{loan}/reminder-schedules`: latest enrolments, paged.
- `GET /api/v1/loans/{loan}/reminder-schedules/{recipient}/{category}/revisions`: retained revisions, paged.
- `GET /api/v1/loans/{loan}/reminder-schedule-attempts`: retained worker outcomes, paged.

Manager permissions are required for these reads. Default page size 20, maximum 100. Superseded or disabled enrolments are not processed. Disabling a schedule leaves its delivery/attempt history intact. Ordinary policy configuration alone does not enrol anyone for automatic delivery.

## Background authorization and transactions

The worker is disabled by default. To enable it for the backend service, set `SHG_REMINDERS_SCHEDULER_ENABLED=true`; `SHG_REMINDERS_WORKER_DELAY_MS` defaults to 60000. Compose passes these settings only to the backend service. The worker is conditional on a servlet web application, so migration/bootstrap commands do not start it. The poll delay is infrastructure timing, not a business reminder frequency; `pollMinutes` controls per-enrolment eligibility and the loan policy's `intervalHours` still limits recipient/item delivery. Quiet hours continue to apply in `shg.business-zone`.

Each poll selects at most 50 due enrolments, ordered by oldest attempt/configuration. Each enrolment runs in its own transaction. The existing authorization-policy lock serializes competing replicas, recipient revocations, financial operations and delivery; due eligibility is rechecked under this lock before creating any records. Concurrent polls cannot create duplicate deliveries. A restart discovers retained enrolments and attempts; there is no in-memory delivery cursor or implicit account grant. No HTTP endpoint can invoke a global poll or bypass manager authorization.

An enrolment retains its manager and authorization version. Background processing never installs a thread-local user login or browser session. It rechecks that the manager is active, has completed initial password setup, has the retained authorization version, still holds organization `REMINDER_SEND`, and still has both view permissions for this loan. A changed authorization version requires explicit re-enrolment, even if current permissions otherwise allow access. Current recipient eligibility is rechecked separately. Policy revisions must still match the enrolment; a changed policy requires explicit review/re-enrolment. No automatic migration of old delegations occurs.

Attempts record `DELIVERED`, `NO_ELIGIBLE_ITEMS`, `DISABLED` (loan policy), `QUIET_HOURS`, `STALE_POLICY`, `AUTHORIZATION_REVOKED` or `RECIPIENT_UNAVAILABLE`. These outcomes respect the enrolment poll interval. Delivery, run history, attempt, audit and notice records commit atomically. An unexpected failure rolls back that transaction; the worker independently records a safe `FAILED` attempt and backoff, without copying SQL, contact text or exception messages into records/logs. If even failure-history/audit persistence is unavailable, it logs only revision ID and exception class and retries on a later poll. No claim of exactly-once execution is made; committed deliveries use retained cooldown history and locked due checks.

## Payment-review notices

`POST /api/v1/loans/{loan}/payment-reminder-runs` explicitly delivers payment notices with the same manager authorization, policy, recipient checks, CSRF and idempotency rules as installment runs. Body: `expectedPolicyRevision`, `recipientId`, `reason`. The `PAYMENT_REVIEW` schedule uses the same delivery path.

Only the draft's latest submission is considered. Existing payment-domain authorization contracts determine whether a recipient is eligible:

| Kind | Source and recipient |
|---|---|
| `AWAITING_VERIFY` | Currently SUBMITTED; recipient has scoped verification permission and is not a payment contributor |
| `AWAITING_APPROVAL` | Currently VERIFIED; recipient has organization final-approval permission, is not a contributor/verifier and has not prepared any retained allocation plan for that draft |
| `PAYMENT_CORRECTION` | Currently RETURNED_FOR_CORRECTION; recipient is the submitter with scoped recording permission |

An approval notice does not imply that an allocation plan, evidence or other approval precondition is complete. The normal decision API rechecks all prerequisites. Terminal REJECTED payments are not advertised as editable; APPROVED/REVERSED and superseded submissions produce no new review notices. No reviewer is selected by role name, assignment hierarchy or implicit escalation rule.

The personal inbox/acknowledgement routes remain unchanged. Payment notices add `submissionId`; their `installmentId`, `dueDate` and `unpaidAmountAtDelivery` are null. Installment notices have `submissionId: null`. Payment reminders carry no purported outstanding amount. Their cooldown is per recipient/submission/kind, so a genuine workflow transition can produce a different notice without waiting for the previous kind's interval. Historical notices remain snapshots after resolution; current recipient ownership and financial view scope are still required to read or acknowledge them. Counts reflect unread snapshots, not unresolved live tasks.

Each candidate query is bounded at 1000; larger loans fail explicitly and require a future batched worker. The schema enforces source-kind and same-loan references, retained enrolment revisions/attempts and existing recipient ownership constraints. Ledger and approval records are never changed by this module.

## Remaining work

Configurable escalation targets/delays, follow-up-date and closure reminders, full operational dashboards, notification retention expiry, per-enrolment timezone policy and SMS/WhatsApp remain pending. This increment deliberately imposes no unconfirmed escalation hierarchy. Production acceptance still requires operational monitoring of FAILED/paused attempts and capacity checks; scheduler enablement alone is not production acceptance.
