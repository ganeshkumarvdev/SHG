Frontend integration: `GET /api/v1/auth/capabilities` is implemented for the current session only. Response: `{ asOf, grants: [{ permission, scopeKind, scopeId, includeDescendants, validUntil }] }`. All data is computed under the security-policy shared lock; account freshness and dated role/scope effectiveness are rechecked. The response is `no-store`. It is a coarse navigation hint, never an action-eligibility or cross-group authorization contract.

V19 adds organization-authorized POST user password-reset-grants/revocation and a CSRF-protected unauthenticated POST auth/password-resets redemption endpoint. No public username reset-request or token retrieval route is exposed. See [recovery contract](../../backend/ACCOUNT_RECOVERY.md).

V18 adds scoped loan closure eligibility, immutable request/history, independent verification/final Admin decisions and private bank-evidence APIs under /api/v1/loans/{loan}. See [loan closure contract](../../backend/LOAN_CLOSURE.md).

V17 adds GET dashboard/operations, reports/loans and reports/payments, plus CSRF-protected POST loan/payment CSV exports. Every result intersects REPORT_VIEW and underlying group/financial scope; exports additionally intersect REPORT_EXPORT. See [operational report contract](../../backend/OPERATIONAL_REPORTS.md).

V16 adds explicit reminder enrolment/history/attempt APIs and payment-reminder-runs; existing personal inbox records can reference a payment submission instead of an installment. See [scheduled reminder contract](../../backend/SCHEDULED_REMINDERS.md).

V15 installment reminder policy/run, personal inbox, read acknowledgement and notification-summary APIs are documented in [NOTIFICATIONS.md](../../backend/NOTIFICATIONS.md). Delivery is explicit and audited; scheduled workers remain pending.

Current implementation addition: loan follow-up create/latest-list and retained revision APIs are documented in [FOLLOWUPS.md](../../backend/FOLLOWUPS.md). All contact reads/writes require scoped FOLLOWUP_RECORD and LOAN_VIEW. No financial posting occurs.

# REST API specification proposal

V13 implements [normalized bank-payment CSV preview/import, independent matching, retained unlinks and unmatched/timing summaries](../../backend/BANK_RECONCILIATION.md). Reads require scoped reconciliation/loan/payment view; commands additionally require organization reconciliation management. Matching is one-to-one, exact amount/currency/loan/kind and separate from original import. No reconciliation route writes the financial ledger or certifies a bank closing/principal balance. Native bank formats need explicit adapters.

V12 implements [dual-Admin full payment reversals and private supporting evidence](../../backend/PAYMENT_REVERSALS.md). Pending requests are non-posting; a different authorized Admin confirms clean bank support and posts exact compensation. Read projections expose effective REVERSED status while preserving original approval/history, gross/reversed/net receipt totals and net installment availability. Settled/closed loans and repeat reversal are blocked. Bank import/reconciliation remains pending.

V11 implements [Admin final payment decisions, atomic posting and financial projections](../../backend/PAYMENT_POSTING.md). Final review requires organization REPAYMENT_APPROVE plus scoped view and excludes the verifier/all facts/allocation contributors. Positive approval posts exact current plan allocations and a balanced receipt-control ledger; negative return/rejection posts nothing. Submission status now includes APPROVED. Separate approval/ledger reads and approved-schedule unpaid projections are scoped, with no claim of bank reconciliation or principal/interest splits.

V10 implemented contract: [non-posting manual allocation plans](../../backend/ALLOCATION_PLANS.md). Scoped verified sources on approved active MANUAL loans can be previewed and prepared against exact schedule IDs, with unapplied excess and explicit advance intent. History is immutable, totals reconcile exactly and receipt integrity is rechecked. REPAYMENT_ALLOCATE plus scoped view is required to prepare/preview. These routes do not approve payments, reserve installments or post ledger entries.

V9 implemented loan contracts: [Admin loan approval and allocation settings](../../backend/LOAN_APPROVAL.md). Registration accepts an optional Admin-selected allocation mode; new settings history and loan approval endpoints retain exact source IDs. Admin organization authority is required for selection/approval. MANUAL loans with current effective bank snapshots can become ACTIVE; AUTOMATIC selections remain blocked on unconfirmed calculation rules. This is loan approval only; final payment approval and ledger posting remain pending.

Latest V7 contract: [PAYMENT_REVIEW.md](../../backend/PAYMENT_REVIEW.md) specifies implemented draft submissions, scoped queue/detail/history and independent verification decisions. Expected versions, current permission/scope, clean hash-pinned proof, immutable history and no-self-review are enforced on the server. VERIFIED remains non-posting; approval/ledger/allocation endpoints are not implemented. This contract supersedes earlier statements that all repayment submission/verification routes are unimplemented.

Latest intake/evidence contract (2026-11-21): [REPAYMENT_INTAKE.md](../../backend/REPAYMENT_INTAKE.md) defines author-owned `/repayment-drafts`, retained corrections/cancellation, private multipart proof upload, security scanning, scoped attachment downloads and mandatory current-revision proof readiness. It takes precedence over the early repayment catalogue for the implemented subset. No submitted/verified/approved financial state or posting endpoint is enabled.

Current financial capture contracts (2026-11-19): bank/branch, draft registration, immutable /term-versions and /schedule-versions APIs are implemented. The runtime contract linked below takes precedence over the early financial catalogue for exact DTOs, retry headers, expected versions and account privacy. Activation, payment/ledger/balance, reports, closure and verified attachments remain unimplemented. Public Swagger remains disabled.

[Current bank/loan contracts](../../backend/BANKS_AND_LOANS.md); [validation evidence](../../backend/VALIDATION.md).

Original proposal status: initial contract catalogue, not a finalized machine-readable OpenAPI file. Source: BRD workflows and architecture. Implemented subsets are identified above and in the runtime contracts below. Final approval/allocation rules remain gated by client answers. Base path `/api/v1`; JSON DTOs with Jakarta validation. OpenAPI/Swagger will describe actual implemented routes, session/CSRF requirements, permissions, errors and examples; no generated entity schemas.

Implementation update (2026-11-19): the account/session/administration subset is now implemented. See [current runtime contracts](../../backend/AUTHENTICATION.md) for exact DTOs and authorization. Bootstrap is local/non-web, users receive temporary passwords requiring change, role grants and their scopes are created atomically, and revocation uses `/role-assignments/{assignmentId}/revocation`. Proposed reset, standalone scope-assignment, group/member and financial routes in the catalogue below are not enabled. Public Swagger remains disabled pending deployment controls.

Latest update: geography/group/member APIs are now implemented as specified in [GROUPS_AND_MEMBERS.md](../../backend/GROUPS_AND_MEMBERS.md), including staff metadata, dated enrollment/exit, scoped lists/history and separate contacts. That document takes precedence over the early catalogue for the implemented subset. Registration uses `/groups/{id}/members`; there is no unscoped orphan-person POST endpoint. Financial, reset, report and formal group-closure workflows remain unimplemented. Public Swagger is still disabled.

## Common contract

UUID identifiers; ISO `YYYY-MM-DD` business dates; UTC ISO-8601 instants; decimal money strings such as `"2000.00"` plus `currency: "INR"`. Do not use JSON binary floating-point values for money. Explicit input scale/range checks. Locale through Accept-Language (`ta`/`en`) and user preference; stable error codes, permission codes and enum values remain language-neutral.

Pagination proposal: `page` zero-based, default size 20, maximum 100, allowlisted sort columns plus stable ID tie-breaker. Response `{items,page,size,totalElements}`; totals are scoped before aggregation. Bounded date ranges for reports. Never echo unrestricted user-supplied SQL/sort expressions. Mutable responses carry `version`; commands include expected version. Stale version returns 409. Financial commands require `Idempotency-Key`; replays obey the workflow policy and current authorization.

Success: 200 read/update/decision, 201 creation with Location, 202 queued export/reset, 204 logout/deactivation where applicable. Session expiry uses 401 JSON, not an HTML login redirect. 403 means authenticated but denied permission/CSRF; inaccessible resource IDs use consistent 404. 400 malformed/validation errors; 409 state, duplicate or idempotency conflict; 413 size, 415 unsupported media, 429 rate limit with Retry-After. 503 for temporary dependencies/lock retry exhaustion; never report success after rollback.

Central error format is ProblemDetail (`application/problem+json`) with `type`, `title`, `status`, safe `detail`, `instance`, stable `code`, `correlationId` and optional `fieldErrors`. No stack traces, SQL, secrets or out-of-scope record descriptions. All endpoints below also require valid account, applicable scope and state checks; a permission label alone is insufficient.

## Authentication and administration

| Method / route | Purpose / DTO | Guard |
|---|---|---|
| GET /auth/csrf | Return materialized CSRF token/header name; no-store | Narrow bootstrap access |
| POST /auth/login | `{login,password}` → session and safe account summary | CSRF, rate limit, generic failures |
| POST /auth/logout | Invalidate session; fetch fresh CSRF afterwards | CSRF |
| GET /auth/me | Identity, effective scoped capability summary, language | Authenticated; UI hints are not authorization |
| POST /auth/password-reset-requests | `{login}` → generic accepted | Rate limit; delivery policy required |
| POST /auth/password-resets | `{token,newPassword}` | Single-use token, CSRF policy |
| POST /auth/password-changes | `{currentPassword,newPassword}` | Authenticated, reauthentication |
| GET, POST /users | Paged accounts / provision account | USER_MANAGE and delegation scope |
| GET, PATCH /users/{id} | Safe profile / permitted fields plus version | USER_MANAGE; constrained self-profile separately |
| POST /users/{id}/deactivation | Reason/version; preserve history | USER_MANAGE; protect last admin |
| POST /users/{id}/activation | Reason/version | USER_MANAGE |
| GET, POST /roles | Role catalogue / create named role | ROLE_MANAGE |
| PATCH /roles/{id} | Name/enabled/version, no executable policy expression | ROLE_MANAGE/delegation ceiling |
| GET /permissions | Server-supported catalogue | ROLE_MANAGE |
| PUT /roles/{id}/permissions | Permission IDs, reason, version | ROLE_MANAGE/delegation ceiling |
| POST /users/{id}/role-assignments | Role and effective dates, reason | ROLE_MANAGE |
| POST /users/{id}/scope-assignments | Role ID, GROUP/GEOGRAPHY/ORGANIZATION target, validity | GROUP_ASSIGN plus grant authority; organization grants elevated |
| POST /users/{id}/assignments/{assignmentId}/end | Effective end and reason/version | Same guarded grant authority |

No arbitrary delete of historical role/assignment actions. Password-reset routes remain disabled until secure delivery/identity verification is defined.

## Master data, groups, members and loans

| Method / route | Purpose | Guard |
|---|---|---|
| GET, POST /geographical-units | Scoped hierarchy / create | View scope; GEOGRAPHY_MANAGE for writes |
| PATCH /geographical-units/{id} | Controlled metadata/parent changes | GEOGRAPHY_MANAGE; audit access impact |
| GET, POST /groups | Scoped search / create | GROUP_VIEW / GROUP_CREATE |
| GET, PATCH /groups/{id} | Group profile / approved editable fields | GROUP_VIEW / GROUP_UPDATE |
| POST /groups/{id}/status-changes | Reason, target status, version | GROUP_UPDATE and lifecycle policy |
| GET /groups/{id}/members | Scoped membership list with limited DTO | MEMBER_VIEW |
| GET, POST /members | Scoped search / person registration | MEMBER_VIEW / MEMBER_CREATE |
| GET, PATCH /members/{id} | Permitted personal fields / update | MEMBER_VIEW / MEMBER_UPDATE |
| POST /groups/{id}/memberships | Member ID, joining date | MEMBER_CREATE or agreed membership permission |
| POST /groups/{id}/memberships/{membershipId}/exit | End date/reason/version | MEMBER_UPDATE; preserve history |
| GET, POST /banks | Bank master | Authorized reference view / BANK_MANAGE write |
| GET, POST /banks/{id}/branches | Branch master | Authorized reference view / BANK_MANAGE write |
| PATCH /banks/{id}, /branches/{id} | Master corrections/deactivation | BANK_MANAGE |
| GET, POST /groups/{id}/loans | Loan list / bank loan registration | LOAN_VIEW / LOAN_CREATE |
| GET, PATCH /loans/{id} | Loan details / draft fields only | LOAN_VIEW / LOAN_UPDATE |
| POST /loans/{id}/term-versions | Retained bank terms/evidence/effective date | LOAN_UPDATE; amendment policy |
| POST /loans/{id}/activation | Validated terms and bank schedule | LOAN_UPDATE; policy gates |
| GET /loans/{id}/schedules | Applicable/history schedule and derived due amounts | LOAN_VIEW |
| POST /loans/{id}/schedule-versions | Explicit bank-issued installments/evidence | LOAN_SCHEDULE_MANAGE; no assumed generator |

Member self-service routes are deferred; do not expose group member list through a future self-profile permission. Geography and master read permissions need final catalogue review rather than anonymous access.

## Repayment and evidence operations

| Method / route | Purpose | Guard |
|---|---|---|
| POST /loans/{id}/repayments | Submit PaymentSubmission DTO | REPAYMENT_RECORD; idempotent |
| GET /repayments, /repayments/{id} | Scoped queue / retained revisions and decisions | REPAYMENT_VIEW proposed |
| POST /repayments/{id}/corrections | New revision from returned item | REPAYMENT_RECORD; expected version |
| POST /repayments/{id}/verifications | Verify exact revision/evidence | REPAYMENT_VERIFY; separation of duties |
| POST /repayments/{id}/returns | Stage, reason, revision/version | REPAYMENT_RETURN plus stage authority |
| POST /repayments/{id}/rejections | Stage, reason, revision/version | REPAYMENT_REJECT plus stage authority |
| POST /repayments/{id}/approvals | Verified revision/version, validated allocations, reason/reference | REPAYMENT_APPROVE; idempotent, not own submission |
| POST /repayments/{id}/reversal-requests | Reason/evidence/original posting | REPAYMENT_REVERSE_REQUEST |
| POST /reversal-requests/{id}/approvals | Version/reason | REPAYMENT_REVERSE_APPROVE; compensating posting |
| POST /reversal-requests/{id}/rejections | Reason/version | Reversal review authority |
| POST /repayments/{id}/revisions/{revision}/attachments | Multipart quarantined evidence | REPAYMENT_RECORD plus revision editability |
| GET /attachments/{id}/status | Processing state | Parent authorization, uploader visibility policy |
| GET /attachments/{id}/content | Authorized CLEAN evidence download | Parent view and sensitive evidence policy |
| GET /loans/{id}/ledger | Immutable original/reversal/net history | LOAN_VIEW; field restrictions |

`PaymentSubmission` fields: paymentDate, amount, currency, mode, optional bankReference/receiptReference, attachmentIds, remarks. Loan is the URL parent; submittedBy/status/balance are server-derived. Verification DTO: revisionId, expectedVersion, evidence acknowledgement/reference. Approval allocation DTO: scheduleId and decimal principal/interest/charges. Caller-proposed allocation is untrusted and validated against confirmed policy. Server-generated allocation is not selected until rules exist.

Approval response: submissionId, revisionId, state, version, approvalId, ledgerEntryId, approvedAt, allocation summary and balance snapshot with `asOf`/basis labels. Pending operations never return an official paid balance. No PUT/PATCH/DELETE endpoint for approved financial records. The DTO must not imply bank settlement equivalence.

## Closure, monitoring and reporting

| Method / route | Purpose | Guard |
|---|---|---|
| POST /loans/{id}/bank-balance-observations | Retain manually evidenced bank figure/date | Proposed reconciliation capture authority |
| POST /loans/{id}/reconciliation-reviews | Compare evidence/subledger, retain result | Proposed independent reconciliation review authority |
| GET /loans/{id}/reconciliation-reviews | Evidence/history, no automatic adjustment | LOAN_VIEW with sensitive-data policy |
| POST /loans/{id}/closure-requests | Bank reference/date, evidence, reconciliation reference | LOAN_CLOSURE_REQUEST |
| POST /closure-requests/{id}/verifications | Verify exact evidence/version | LOAN_CLOSURE_VERIFY |
| POST /closure-requests/{id}/approvals | Recheck eligibility and close atomically | LOAN_CLOSURE_APPROVE; idempotent |
| POST /closure-requests/{id}/rejections | Reason/version | Closure decision authority |
| POST /closure-requests/{id}/returns | Reason/version; evidence correction requires re-verification | Closure review authority |
| POST /closure-requests/{id}/attachments | Typed quarantined closure evidence | LOAN_CLOSURE_REQUEST and editable request |
| GET, POST /groups/{id}/follow-ups | History / contact, visit, outcome, next date | Scoped view / FOLLOWUP_RECORD |
| GET /notifications | Own inbox, bounded paging | Current recipient only |
| POST /notifications/{id}/read | Mark own notification read | Current recipient only |
| POST /groups/{id}/reminders | Enqueue permitted reminder | REMINDER_SEND; cadence/deduplication policy |
| GET, PUT /notification-settings | Preferences; operational cadence/escalation rules separately guarded | Own preference / NOTIFICATION_CONFIGURE |
| GET /dashboards/summary | Role-neutral scoped metrics/filters | REPORT_VIEW; no implicit Admin bypass |
| GET /reports/{reportCode} | Allowlisted report/filter/projection | REPORT_VIEW and scope |
| POST /report-exports | ReportCode, filters, PDF/CSV/XLSX, locale | REPORT_EXPORT; bounded resource use |
| GET /report-exports/{id}, /report-exports/{id}/content | Status / private generated artifact | Owner and current report scope; expiry |
| GET /audit-events | Scoped, redacted audit search | AUDIT_VIEW |

Report codes cover BRD §16: groups/members/group loans/history; active/closed/upcoming/overdue/outstanding/disbursement; daily/monthly/pending/approved/rejected/reversed repayments; CO/Assistant/CRP activity, follow-up and user activity. Dates distinguish payment date, approval timestamp and posting effective date explicitly. PDF/XLSX rendering libraries are deferred until real templates and Tamil font/export requirements are confirmed. Generated downloads require the same privacy policy as their source.

Reconciliation permissions and several proposed view/return/reversal/closure permissions are additions for client review, not granted by default. No savings/internal loan/offline/SMS APIs are introduced. Final OpenAPI acceptance requires schema validation, authorization examples, negative tests and exact field limits.
