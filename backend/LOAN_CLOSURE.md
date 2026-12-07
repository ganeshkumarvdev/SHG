# Evidence-backed loan closure

V18 implements full-settlement loan closure: an authorized requester, a different verifier, and a third final Admin. It does not calculate interest/charges, waive debt, allocate receipts, create settlement adjustments, reopen loans, or close the SHG group. A zero schedule projection alone cannot close a loan.

V20 corrects terminal rejection handling: a current submission rejected by verification or final Admin review is resolved non-posting intake and does not permanently block closure. Its draft, submitted facts, evidence and decision remain retained. Drafts, returned-for-correction claims, submitted/verified claims and mismatched current revisions remain blockers.

## Eligibility and financial meaning

`GET /api/v1/loans/{loan}/closure-eligibility` returns the current loan version/status, financial fingerprint, business date and blocker codes. It evaluates the approved bank schedule, official net allocations, unapplied receipts, payment workflow state and all imported bank/payment matches. External bank confirmation and evidence are additional requirements even when the blocker list is empty.

| Blocker | Meaning |
|---|---|
| APPROVED_LOAN_REQUIRED | No pinned Admin-approved loan/schedule |
| LOAN_NOT_ACTIVE_OR_SETTLED | Loan is not ACTIVE or an existing SETTLED loan |
| SCHEDULE_UNPAID | Any approved installment has a nonzero net unpaid amount |
| UNAPPLIED_RECEIPTS | An unreversed receipt has unapplied funds; disposition is a separate future workflow |
| UNRESOLVED_REPAYMENT | Intake is pending or current facts differ from submitted facts; cancelled drafts and consistently rejected current submissions are terminal exceptions |
| PAYMENT_REVERSAL_PENDING | An original payment has an undecided reversal request |
| BANK_RECONCILIATION_SOURCE_REQUIRED | No bank payment statement source has been retained |
| UNMATCHED_BANK_TRANSACTIONS | A canonical imported bank row lacks an active match |
| UNMATCHED_LEDGER_EVENTS | An original payment or reversal event lacks an active bank match |

Full reversals remain retained; original and compensation bank events must both be reconciled. Partial payments leave dues outstanding. Zero-value schedule lines do not create dues. Cancelled abandoned intake does not count as unresolved, but retained payment/ledger history is not removed. This workflow cannot turn external write-offs, discounts, unexplained charges or unapplied funds into settled internal amounts.

The normalized bank-payment CSV has no authoritative closing/principal balance. Closure therefore additionally requires a retained bank closure/settlement document, a recorded bank outstanding amount of exactly `0.00`, and separate verifier and Admin confirmations that bank zero dues, all required charges and the bank statement reconciliation have been checked against the evidence. These are accountable human attestations, not an automatic claim of bank-document authenticity. The bank closure date must be historical/current and cannot precede recorded official payment dates or bank booking/value dates; late administrative posting timestamps are not treated as bank transaction dates.

General financial/reconciliation APIs continue to report `bankReconciled: false` / `bankBalanceCertified: false`: payment matching alone does not certify a bank GL or principal balance. The approved closure record and its bank evidence form a distinct formal closure attestation.

## Permissions and separation

All closure/evidence reads require effective `LOAN_VIEW`, `REPAYMENT_VIEW`, `RECONCILIATION_VIEW` and new `LOAN_CLOSURE_VIEW` covering the same loan's group. Requests additionally require scoped `LOAN_CLOSURE_REQUEST`. Verification requires new scoped `LOAN_CLOSURE_VERIFY`. Final decisions require organization `LOAN_CLOSURE_APPROVE` plus the scoped read capabilities. No role name bypass or automatic role grant is introduced.

The requester cannot verify or finally approve their own request. The verifier cannot finally approve it. Thus every approval retains three distinct accounts. Admins, Leaders and Assistants may participate through explicit permissions and assignments; final approval remains organization-authorized Admin-side authority. Every API rechecks current session/account/password/authorization-version and effective assignments; frontend checks are insufficient.

## APIs

All commands require session/CSRF protection and an `Idempotency-Key`, except the scanner action whose immutable result is safely repeatable. Lists use page default 0, size default 20, maximum 100.

| Method | Route under `/api/v1/loans/{loan}` | Purpose |
|---|---|---|
| GET | `/closure-eligibility` | Current internal prerequisite blockers |
| POST | `/closure-requests` | Create immutable request revision |
| GET | `/closure-requests` | Paged retained history |
| GET | `/closure-requests/{request}` | Request, participants, decision reasons and selected proof hashes |
| POST | `/closure-requests/{request}/verification-decisions` | Independent VERIFIED or REJECTED decision |
| POST | `/closure-requests/{request}/approval-decisions` | Final Admin APPROVED or REJECTED decision |
| POST | `/closure-requests/{request}/evidence` | Owner-only PDF/PNG/JPEG multipart upload |
| GET | `/closure-requests/{request}/evidence` | Paged authorized evidence metadata |
| POST | `/closure-requests/{request}/evidence/{id}/security-scan` | Owner-triggered server scanner |
| GET | `/closure-requests/{request}/evidence/{id}/content` | Authorized clean/hash-checked attachment download |

Request body: `expectedRequestRevision` (0 initially), `expectedLoanVersion`, `bankClosureReference`, `bankClosureDate`, `bankOutstandingAmount` (exact decimal string), `reason`. Only one unresolved request may exist per loan. A rejected request remains retained; a new revision requires current eligibility, loan version and bank facts. No edit/delete endpoint exists.

Verification body: `expectedRequestRevision`, `verdict` (VERIFIED/REJECTED), `bankZeroBalanceConfirmed`, `allChargesSettled`, `bankStatementReconciled`, `evidenceIds`, `reason`. Positive verification requires all confirmations and 1–10 distinct clean files owned by this request. Rejection selects no proof and can resolve a stale/ineligible pending request without changing money or loan status.

Final body: `expectedRequestRevision`, `verdict` (APPROVED/REJECTED), the same three confirmations, `reason`. A VERIFIED request is required. Approval inherits the exact verified proof, rereads bytes/hashes, rechecks eligibility and requires all confirmations again. Rejection can resolve a stale VERIFIED request without closing the loan. Positive verification does not mark a loan SETTLED or freeze ongoing financial work; only final approval changes status to CLOSED and increments the loan version once.

Evidence upload uses multipart `file`, `expectedRequestRevision`, `reason`. Only the original requester may upload/scan while the request is REQUESTED. Files remain private, up to ten per request and 10 MiB each, with existing type/signature/image bounds and scan quarantine. Scan transport runs outside database transactions/locks, followed by fresh ownership/permission/state/hash checks before recording clearance. A caller cannot submit a CLEAN verdict. Selected proof is immutable at verification. Downloads require successful clearance and byte/hash consistency, and use attachment/no-store/nosniff headers. Failed transactions remove newly written blobs only on confirmed rollback; uncertain commit outcomes retain them for recovery.

## Concurrency, source changes and database integrity

The request pins a deterministic fingerprint of loan identity/status/version, approved context, official batches/reversals, bank imports/active matches, current intake revisions/status and reversal request history. Any relevant new financial/bank activity after the request requires rejection and a fresh request, even when a new overlapping import has identical payment facts. This conservative rule prevents approval of a changed source under old bank evidence. Old evidence/history remain available.

Service transactions acquire the authorization policy lock and loan lock, reauthorize before retry replay, and commit business rows, proof pins, idempotency and audit together. Competing final decisions can commit only one outcome. Approval inserts a retained decision and atomically updates only the target loan to CLOSED. No ledger entry, repayment allocation or group status is changed. A retry returns the original result after fresh authorization, without repeating the status transition.

Flyway V18 enforces sequential requests, prerequisites/fingerprints, scoped authority, participant independence, exact zero bank amount, same-request clean proof pins, immutable records and one approved closure per loan. Deferred constraints prevent committing VERIFIED without proof or APPROVED without the matching closed/versioned loan. Direct CLOSED transitions and later closed-loan row edits/reopening are rejected. Closed loans reject new repayment intake/revisions/submissions, bank imports, matches and unlinks; existing approval/reversal controls also prevent new posting. Historical financial, bank and closure reads remain available. Closed-loan bank previews are non-writing analyses and do not reopen reconciliation.

Audit actions retain request/verification/decision identifiers and safe hashes/counts/status. Bank references, filenames and document contents are not copied into audit change metadata; user reasons should avoid unnecessary personal information. Approval backup/recovery must preserve both database metadata and private evidence blobs.

## Remaining boundaries

Compromise/partial settlements, write-offs, refunds/unapplied disposition, repayment rescheduling, reopening, group closure obligations, automated document authenticity checks, bank-native balance certification and closure notifications remain separate work. Production acceptance still needs real antivirus-engine checks, recovery drills, monitoring and business acceptance of the external evidence review process. Positive integration fixtures use the ClamAV protocol fixture; Docker smoke checks eligibility/authority blockers, not a real-bank proof approval.
