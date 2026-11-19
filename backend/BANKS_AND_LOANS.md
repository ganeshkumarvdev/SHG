# Banks, draft loans and captured schedules

This increment captures bank facts for review. A registered loan stays `DRAFT`; a schedule stays `CAPTURED`. There is no activation, interest calculation, allocation, repayment, ledger posting, balance, overdue, settlement or closure API. Recorded disbursement is a bank-reported aggregate, not a disbursement accounting journal. Nothing here establishes that a loan has been approved or reconciled.

## Modules and transactions

`banking` owns banks/branches, `loans` owns draft registrations and immutable term versions, and `schedules` owns immutable bank-issued schedule snapshots. The schedule service uses `loans.contract.LoanCaptureDirectory`; loan services use group/bank contracts. Mutable entities do not cross these boundaries. Bank master writes use JPA. Loan/schedule repositories use explicit parameterized JDBC inside the same service-level Spring transaction as audit/idempotency; these insert-only snapshots do not need a mutable JPA model. No additional library was installed.

Every operation validates the current session/account and takes the existing policy lock. Reads use its shared lock, writes use its exclusive lock, followed by the loan row lock for amendments. This conservative global write serialization also protects permission revocation, idempotency and revision assignment. It is suitable for initial correctness, but a throughput bottleneck to measure before future scaling. Editable banks/branches use JPA versions. Financial capture updates require the current loan `expectedVersion`; initial registration returns loan version **1** after attaching initial terms.

## Permissions

| Permission | Required scope/use |
|---|---|
| `BANK_MANAGE` | Organization grant for bank/branch writes |
| `LOAN_CREATE` | Target group's registration |
| `LOAN_VIEW` | Loan lists, details, term and schedule history |
| `LOAN_UPDATE` | New term version for the loan's group |
| `LOAN_SCHEDULE_MANAGE` | New bank schedule version for the loan's group |
| `LOAN_ACCOUNT_VIEW` | Full account reference in a loan already accessible through `LOAN_VIEW` |

V4 adds the three new catalogue permissions (`BANK_MANAGE`, `LOAN_SCHEDULE_MANAGE`, `LOAN_ACCOUNT_VIEW`); it grants none. The deployment operator must explicitly select bootstrap additional permissions, or an administrator possessing each organization capability must delegate within their ceiling. Existing accounts receive no automatic authority.

Bank/branch reference reads require organization `BANK_MANAGE` or a current scoped loan view/create/update/schedule capability covering an existing group. Reference metadata is shared; it contains no SHG account numbers. Bank master management cannot be obtained through a group-scoped `BANK_MANAGE` grant. Loan/group predicates pair each permission with the scope of its own dated role grant. They filter SQL counts/paging before returning results; inaccessible loan/group/nested version IDs return 404. Global loan lists can be empty for an account without loan scope. Account-reference permission in another group does not expose a reference here. Other responses include only a masked suffix (or a complete mask for short references). General audit snapshots and idempotency results omit raw account references.

## API contracts

All routes are under `/api/v1`, require the existing secure session, and unsafe requests require a refreshed `X-CSRF-TOKEN`. JSON unknown fields fail validation. Lists use `page=0`, `size=20`, maximum `size=100`, returning `{items,page,size,totalElements}`. No DELETE APIs exist.

| Method and path | Request/result |
|---|---|
| `GET /banks` | `includeInactive=false` default |
| `GET /banks/{id}` | Bank detail, including historical inactive reference |
| `POST /banks` | `{code,name,reason}` → 201 bank DTO |
| `PATCH /banks/{id}` | `{code,name,active,expectedVersion,reason}` → bank DTO |
| `GET /banks/{id}/branches` | `includeInactive=false` filters both branch and bank activity |
| `GET /branches/{id}` | Branch detail |
| `POST /banks/{id}/branches` | `{code,name,routingReference?,address?,reason}` → 201 branch DTO |
| `PATCH /branches/{id}` | Same mutable fields plus required `active,expectedVersion`; bank identity cannot change |
| `GET /loans` | SQL-scoped list |
| `GET /groups/{group}/loans` | SQL-scoped group list |
| `POST /groups/{group}/loans` | `{branchId,registrationReference,terms,reason}` → 201 capture result |
| `GET /loans/{id}` | Latest captured terms, effective terms ID as of business today, latest captured schedule ID |
| `POST /loans/{id}/term-versions` | `{terms,expectedVersion,reason}` → 201 capture result |
| `GET /loans/{id}/term-versions` | Retained versions, newest revision first |
| `GET /loans/{id}/term-versions/{version}` | Exact owned version, with account privacy |
| `POST /loans/{id}/schedule-versions` | Capture body below → 201 capture result |
| `GET /loans/{id}/schedule-versions` | Captured headers, newest revision first |
| `GET /loans/{id}/schedule-versions/{version}` | Header, entry count, `totalScheduledAmount` |
| `GET /loans/{id}/schedule-versions/{version}/installments` | Paginated exact bank rows |

Bank and branch codes contain 2–60 ASCII letters/digits/underscores/hyphens and start with a letter/digit. Bank codes are case-sensitive unique; branch codes are unique within their bank. Routing reference is optional generic bank metadata, not a fabricated universal IFSC validation/uniqueness rule. New registrations require an active bank/branch. Deactivation preserves history and permits corrections of existing draft captures. Closed/closure-pending groups cannot accept new registrations. Group and branch identity of a loan cannot be edited by the API.

Capture result: `{loanId,versionId,revision,loanVersion}`. `versionId` identifies the terms or schedule version just captured. Responses include a Location header. Errors use the existing safe problem envelope: 400 invalid fields/key, 401 session missing, 403 capability denied, 404 inaccessible identity, 409 stale/conflicting state or reused retry key, 405 unsupported method. Missing `expectedVersion` is invalid, never implicitly zero.

### Bank terms

```json
{
  "effectiveFrom": "2026-11-19",
  "sanctionedAmount": "100000.00",
  "disbursedAmount": "90000.00",
  "sanctionDate": "2026-11-01",
  "disbursementDate": "2026-11-10",
  "accountReference": "BANK-ACCOUNT-REFERENCE",
  "tenure": "As stated in bank letter",
  "frequency": "As stated in bank schedule",
  "sourceReference": "Bank sanction letter reference"
}
```

Required: effective date, positive sanctioned amount, nonnegative disbursed amount, sanction date, tenure, frequency and source reference. A positive disbursed amount requires its date. Optional: account reference, `installmentAmount`, `interestRatePercent` (decimal string, max 4 integer/8 fractional digits), `interestRateBasis`, `interestMethod`, `firstDueDate`, `finalDueDate`. A supplied rate requires its explicit basis; both due bounds require final ≥ first. Rate is metadata only, with no assumed annual/monthly basis or calculation. Effective dates can be retrospective or future. Latest capture is distinguished from the effective-as-of-today version (latest effective date ≤ today, then latest revision); that ID is null if no capture is yet effective. Corrections are new retained versions. A version can never be overwritten, even before loan activation.

All monetary fields are **JSON decimal strings** backed by `BigDecimal` / PostgreSQL `NUMERIC(19,2)`: max 17 integer digits, at most 2 fraction digits, nonnegative magnitude. Responses normalize two fraction digits. Numeric JSON tokens, exponents, negatives, overflow and extra decimal places fail rather than round. No sanction/disbursement inequality, tenure formula, monthly date generator, interest strategy or equality between scheduled principal and disbursement is imposed without bank confirmation. Currency is INR for this SHG scope; multicurrency is not implemented.

### Capturing a bank schedule

```json
{
  "termsVersionId": "UUID-of-this-loans-retained-terms",
  "effectiveFrom": "2026-11-19",
  "sourceReference": "Bank schedule document reference",
  "expectedVersion": 1,
  "installments": [
    {"installmentNumber": 1, "dueDate": "2026-12-19", "total": "5000.00"}
  ],
  "reason": "Initial bank-issued schedule captured"
}
```

Capture 1–1000 rows per request (technical payload bound). Installment numbers are positive and unique per snapshot. Every row supplies its bank due date and total. Supply `principal`, `interest`, `charges` together and their exact sum must equal total, or leave all three unknown. Unknown is retained as null, never guessed zero. Irregular dates, nonconsecutive numbers, zero entries and totals differing from sanction are retained bank facts; finance must review them before future activation. No installment paid/overdue state is inferred. `totalScheduledAmount` is a snapshot sum, **not outstanding or settlement balance**. A corrected schedule is another version referencing terms from the same loan. `latestScheduleVersionId` means latest capture, not approved or effective schedule selection. No approval workflow is implied.

## Retry, integrity and privacy

Registration and each term/schedule POST require `Idempotency-Key`: 8–128 ASCII letters/digits/underscores/hyphens. Keys are scoped to actor, operation and target group/loan. Same decoded DTO/key returns the original small capture result; changed data yields `IDEMPOTENCY_CONFLICT`. Authorization is re-evaluated first, including after account/grant revocation. Replay precedes stale-version and inactive-master checks so a committed result can still be recovered after subsequent changes. The request hash is computed from the decoded canonical DTO; no full request payload is retained. Result, snapshots, parent pointer/version and audit commit together. Concurrent commands serialize; database uniqueness is the final retry/revision backstop. Retention is currently indefinite pending the client's retry-window/retention policy.

Internal `(group_id,registration_reference)` uniqueness prevents duplicate local registration references. This does not establish uniqueness of a real bank loan. External account-reference normalization, reference namespace, duplicate-review rules and multiple-active-loan policy remain unresolved. Activation must stay closed until those controls are agreed. It is possible to retain multiple drafts with distinct internal references for review.

V4 uses typed same-loan composite foreign keys, a deferred initial-terms constraint, positive/scale monetary columns and exact schedule component checks. Terms, schedule headers and installments reject UPDATE, DELETE and TRUNCATE at the database level. Audits retain actor authority and reason. There are no editable approved transactions or ledger tables in this increment. A separate migration owner and restricted runtime DB grants, private source-document evidence storage, encryption/retention controls and an audit read API remain release work. Source references are text, not verified file attachments. Do not enter account numbers into free-text reasons/source references.

## Remaining client decisions and next phase

Obtain authoritative sample bank letters/schedules and confirm rate basis, allocation/rounding, staged disbursements, rescheduling approval/effective policy, multiple active loans and real bank-loan duplicate controls. Confirm payment modes/evidence, submitter/verifier/approver separation, partial/excess/advance amounts, reversals, bank statement reconciliation, overdue/grace and closure proof. Existing membership/geography/privacy/security questions also remain open.

Next implement reviewed loan activation and evidence handling once those policies are recorded, followed by payment submission → verification → approval and immutable repayment ledger with concurrency/reversal/reconciliation tests. Keep bank-reported settlement, scheduled remaining and approved-paid values distinct. Production deployment remains a later phase.
