V19 adds PASSWORD_RESET_ISSUE with no automatic grant. Both it and USER_MANAGE must be organization-scoped; operators cannot reset themselves or higher-privilege targets. Issuer authority is revalidated at redemption. See [recovery contract](../../backend/ACCOUNT_RECOVERY.md).

V18 catalog adds LOAN_CLOSURE_VIEW and LOAN_CLOSURE_VERIFY without automatic grants. Existing LOAN_CLOSURE_REQUEST is scoped and LOAN_CLOSURE_APPROVE requires organization authority, with scoped financial visibility and three-person separation. See [closure contract](../../backend/LOAN_CLOSURE.md).

# Dynamic RBAC and record isolation

V13 adds RECONCILIATION_VIEW and RECONCILIATION_MANAGE with no automatic grants. Reading bank source/matching data requires reconciliation, loan and repayment view permissions each covering the same loan group. Commands require organization-level reconciliation management; group-only management is insufficient. A canonical transaction's original importer cannot confirm its match, and overlap does not transfer provenance. Authorized unlinking withdraws an association without financial effect. Current scope/authority precedes replay. [V13 contract](../../backend/BANK_RECONCILIATION.md).

V12 adds REPAYMENT_REVERSE without automatic grants. Request and decision require both organization REPAYMENT_APPROVE and REPAYMENT_REVERSE plus source-scoped view. Requester cannot decide; only requester can upload/scan pending supporting evidence. Reads require scoped REPAYMENT_VIEW. Scanner result persistence and idempotent retries reauthorize current rights. No role-name bypass or original-contributor exception bypasses the two-Admin rule. [V12 contracts](../../backend/PAYMENT_REVERSALS.md).

V11 now enforces Admin-side final payment review through effective organization `REPAYMENT_APPROVE` plus scoped REPAYMENT_VIEW. Group-only approval grants fail. Reject additionally needs scoped REPAYMENT_REJECT. Original creator, submitter, all retained facts/allocation preparers and current verifier cannot finally review the source. Checks precede idempotent replay. No roles receive automatic grants. Financial loan projections additionally require scoped LOAN_VIEW; approval/ledger source reads require scoped REPAYMENT_VIEW. [Implemented V11 contract](../../backend/PAYMENT_POSTING.md).

V10 introduces scoped `REPAYMENT_ALLOCATE` with no automatic role grants. Both this and REPAYMENT_VIEW must cover the source group to preview/prepare manual plans. Intended recipients are Admin/assigned Leader/Assistant. Reads require scoped view; record authorship alone does not grant plan access. Authorizing a plan never grants final approval; Admin-only final approval and all preparer-contributor checks remain the next implementation gate. [Runtime V10 contract](../../backend/ALLOCATION_PLANS.md).

Latest final-payment authority (2026-11-23): **Admin only** gives final approval. Admin/assigned Leader/Assistant remain eligible verifiers/manual allocation preparers with explicit scoped permissions. Planned final approval requires organization-level `REPAYMENT_APPROVE` plus scoped visibility; a group-only grant must not confer it. Select a final Admin distinct from the verifier and every facts/allocation contributor. These are the policy for future payment approval implementation, not an existing endpoint. [Selected rules and boundaries](BANK_REPAYMENT_POLICY.md).

V9 adds `LOAN_APPROVE`. Loan approval and allocation selection require an active organization assignment carrying this permission, intended for Admin-side operation. A group/geographical assignment alone cannot grant it. Selection/approval endpoints additionally require scoped loan visibility; selecting mode during registration also requires scoped loan creation. Existing roles receive no automatic grant. Read-only approval/settings history requires scoped `LOAN_VIEW`. Current authority is rechecked before idempotent replay. See [V9 contracts](../../backend/LOAN_APPROVAL.md).

V8 adds `REPAYMENT_MANAGE` for Admin/Leader corrections to another author's DRAFT or RETURNED_FOR_CORRECTION intake. Both this permission and `REPAYMENT_VIEW` must independently cover the target group. No role is automatically granted it. All original authors, submitters and retained facts editors are excluded from verification in service and database checks. See [current client clarifications and planned allocation authority](CLIENT_WORKFLOW_CLARIFICATIONS.md).

V7 review authority: original authors with scoped REPAYMENT_RECORD can submit their own current facts. Review queues need scoped REPAYMENT_VIEW; verification/return additionally require scoped REPAYMENT_VERIFY, rejection also REPAYMENT_REJECT. Every permission must cover the target group through its own valid grant. The same account cannot review its own submission regardless of role or permission combination. Named Admin/Leader/Assistant categories need explicit grants and no role-name bypass exists. All grants/revocation are rechecked before idempotent replay. [Exact current rules](../../backend/PAYMENT_REVIEW.md).

Repayment intake update (2026-11-21): REPAYMENT_RECORD permits capture and reading the author's own drafts in scope. New REPAYMENT_VIEW permits reading all drafts/evidence in the same effective group/area scope, without editing another author's draft. V5 grants none automatically. Upload/scan requests require author-plus-record authority; clean downloads require current read authority. Client-selected Admin/SHG Leader/Assistant verifier eligibility will use explicit REPAYMENT_VERIFY and scope when business verification is implemented; security scanning is neither a human decision nor a role-name bypass. [Runtime contract](../../backend/REPAYMENT_INTAKE.md).

Financial capture update (2026-11-19): new BANK_MANAGE, LOAN_SCHEDULE_MANAGE and LOAN_ACCOUNT_VIEW capabilities receive no automatic grants. Bank writes need organization BANK_MANAGE; loan registration/revision/schedule capture require group-scoped LOAN_CREATE/LOAN_UPDATE/LOAN_SCHEDULE_MANAGE. Loan/history reads need LOAN_VIEW and full account references additionally need LOAN_ACCOUNT_VIEW covering that group. Current authorization precedes retry replay. No role-name bypass or approval capability is introduced.

[Current bank/loan contracts](../../backend/BANKS_AND_LOANS.md); [validation evidence](../../backend/VALIDATION.md).

Status: proposed policy design based on BRD §§4–6. Role names are editable business categories; executable permission codes are a server-supported catalogue. Admin assigns roles and catalogue permissions through guarded application APIs. Creating a permission string does not create an executable capability.

Implementation update (2026-11-19): guarded user/role administration and role-bound dated grants/revocation are implemented. Initial administration requires organization-scoped USER_MANAGE / ROLE_MANAGE / GROUP_ASSIGN as applicable; an operator's delegation ceiling is their current organization-level permissions. Self-grants/self-role edits and self-activation changes are prohibited. Privileged changes serialize on a policy-lock row, protect the last credential-ready access administrator, revoke affected sessions and append audit in the same transaction. The local bootstrap defaults to three administration permissions; additional rights require explicit operator selection. See [runtime policy and setup](../../backend/AUTHENTICATION.md). This is a conservative implementation baseline pending final client privilege/dual-control validation, not automatic authority for every Admin role or geographical role manager.

The operational group/member increment now enforces scope inside SQL before detail, list and count results. V3 adds GEOGRAPHY_MANAGE and MEMBER_CONTACT_VIEW without automatic grants. Contact visibility requires view/contact authority in a current visible membership context. Person edits require authority over every linked group context; membership exit changes only the permitted group relationship. Shared policy locks on domain reads serialize with revocation/relocation writes. Group moves need global GROUP_ASSIGN in addition to scoped GROUP_UPDATE. [Implemented contracts and privacy defaults](../../backend/GROUPS_AND_MEMBERS.md).

## Access decision

Allow only when the account is active and there exists an effective role assignment for which **the same role** both grants the requested permission and has an effective scope covering the resource. Also enforce object state, personal-record rules and separation of duties. Default deny. Never form an unrestricted Cartesian product of all roles and all scopes.

Scopes: explicit group, explicit geographical unit (with explicit descendant inclusion), explicit organization-wide grant, or own-member record. Organization scope is separately granted and audited; `Admin` is not an authorization bypass. Validity is proposed as half-open intervals `[from,to)` evaluated by server time; historical assignment gives no present access. Expired/deactivated grants take effect on subsequent requests. Reports requesting historical periods still use current access unless a distinct historical-access policy is approved.

Leader grants are group-only by default. CO, Assistant and CRP can receive explicit groups/areas; neither job title nor village residence grants access. Member self-access derives from the account's member link and whitelisted DTO fields, not general access to every member of that group. Overlapping roles provide access only through a valid permission/scope pair. Group relocation and hierarchy changes require access-impact review and audit because descendant grants may change visibility.

## Proposed role templates, not final entitlements

| Category | Suggested starting capabilities | Scope / limits |
|---|---|---|
| Admin | USER_MANAGE, ROLE_MANAGE, GROUP_ASSIGN; operational permissions separately selected | Explicit organization scope; financial approvals separately granted |
| SHG Leader | GROUP_VIEW, MEMBER_VIEW limited fields, LOAN_VIEW, REPORT_VIEW; REPAYMENT_RECORD optional | Assigned groups only; no self-approval |
| SHG Member | Proposed MEMBER_SELF_VIEW | Disabled first release; personal DTO only |
| CO | GROUP_VIEW, LOAN_VIEW, FOLLOWUP_RECORD, REPORT_VIEW | Assigned groups/areas; approval authority unconfirmed |
| Assistant | GROUP_VIEW, LOAN_VIEW, REPAYMENT_RECORD, proposed REPAYMENT_VIEW | Assigned groups/areas; verification of others requires explicit policy |
| CRP | GROUP_VIEW, LOAN_VIEW, FOLLOWUP_RECORD, REPORT_VIEW | Assigned groups/areas; no implied verification or approval |

Preserve the BRD catalogue: GROUP_VIEW/CREATE/UPDATE/ASSIGN, MEMBER_VIEW/CREATE/UPDATE, LOAN_VIEW/CREATE/UPDATE, REPAYMENT_RECORD/VERIFY/APPROVE/REJECT, REMINDER_SEND, FOLLOWUP_RECORD, REPORT_VIEW/EXPORT, LOAN_CLOSURE_REQUEST/APPROVE, USER_MANAGE, ROLE_MANAGE. Proposed additions require review: REPAYMENT_VIEW, REPAYMENT_RETURN, REPAYMENT_REVERSE_REQUEST/APPROVE, LOAN_SCHEDULE_MANAGE, LOAN_CLOSURE_VERIFY, AUDIT_VIEW, GEOGRAPHY_MANAGE, BANK_MANAGE, NOTIFICATION_CONFIGURE, MEMBER_SELF_VIEW. Attachment authorization also requires the relevant parent record's view/submit permission.

## Enforcement paths

1. SecurityFilterChain authenticates requests and denies unlisted routes. Login/reset/CSRF bootstrap receive narrowly defined anonymous access; no public financial APIs.
2. Service-level authorization evaluates permission, matching role scope and object-specific rules for every command/query, including non-HTTP calls.
3. Repository query predicates constrain results before pagination, counts and aggregates. Never fetch all rows then filter in memory. For child IDs derive loan/group scope from persisted relationships; reject mismatched URL parent/child IDs.
4. Detail, bulk operations, search suggestions, workflow queues, dashboard counts, attachment downloads and exports use the same predicate. Out-of-scope IDs receive consistent not-found behavior to limit enumeration.
5. Jobs run with explicit bounded system authority. Each notification/export result remains restricted to the intended recipient. Recheck access when exporting or downloading deferred results.

Session principal identity is not a permanent permission snapshot. Load effective permissions and assignments per request initially; avoid long-lived authority caches. Check account/authorization version each authenticated request; role and assignment changes invalidate affected sessions or their authorization versions. Financial commands recheck authorization and state inside their transaction. A concurrent revocation ordering policy must be specified: proposed mutation holds a shared policy/account guard while revocation obtains the exclusive guard, so revocation commits before any later-authorized command.

## Privilege administration controls

ROLE_MANAGE alone must not permit unrestricted privilege escalation. Define an allowed delegation ceiling and explicit grant authority for organization scope and sensitive permissions. Reject changes exceeding the administrator's delegation authority; ordinary users cannot grant themselves elevation. Protect the last active account able to administer access, and provide an audited out-of-band bootstrap/recovery procedure without checked-in credentials. Exact dual control for high-privilege changes is a client/security decision.

All grants, revocations, role edits and failed sensitive access attempts record actor, effective role/permission, scope, reason and timestamp, avoiding raw secrets. Deactivation invalidates sessions and reset credentials while preserving past decisions. Do not allow role changes to erase who originally submitted a payment.

## Separation of duties

Self-approval is prohibited, including after reassignment or role changes. Compare approver against the immutable original submitter and authors of the approved submitted revision. Proposed stronger default: submitter cannot verify and verifier differs from approver; client must confirm staffing feasibility before activation. Unconfirmed roles receive no verification/approval capability. Reversal and closure require their own permissions and evidence; administrative scope does not bypass these checks.

PostgreSQL row-level security is a possible additional control, not selected for the initial implementation because per-user context and connection-pool cleanup require careful design. Backend scoping, database grants and isolation tests are mandatory regardless. Revisit RLS if the threat model or organization tenancy changes.
