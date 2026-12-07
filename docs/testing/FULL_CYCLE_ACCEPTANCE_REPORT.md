# NammaSHG full-cycle acceptance report

Date: 2026-12-07. All records in this report are synthetic **SAMPLE ONLY** data.

## Result and scope

The recorded full business journey passed 21 feature scenarios, with 52 implemented workspaces visited in valid contexts. Supplemental checks passed 5 scenarios. The financial cycle was rerun on a fresh database after its closure fix; the later PDF viewing correction received separate actual-browser and desktop/mobile regression retests.

Tests used the actual production Angular build, Nginx HTTPS, Spring Boot backend, PostgreSQL and a real ClamAV engine. Business commands went through authenticated HTTP APIs and reviewed browser forms; there was no intercepted/mocked API in this cycle and no SQL seeding. Read-only SQL was used afterward to inspect integrity. The separate frontend regression suite uses controlled API fixtures and is reported separately.

The user’s saved `shg-local-testing` database, accounts and records were preserved. No production deployment, GitHub push, Windows trust change or real email/SMS was performed.

## Verification layers

| Layer | Result |
| --- | --- |
| Backend unit/MVC tests | 45 tests; 0 failures, 0 errors, 0 skipped |
| Backend PostgreSQL/Testcontainers integration | 201 tests; 0 failures, 0 errors, 0 skipped |
| Frontend unit tests | 11 passed |
| Desktop/mobile browser regressions | 36 passed, including filter, manual-context and protected PDF download regressions |
| Controller/lookup contract check | 52 workspaces, 170 references match backend controllers |
| Typecheck, formatting, production build/artifact checks | Passed |
| Actual HTTP observations in full cycle | 296; expected denials are recorded separately from successful writes |

Backend integration tests also exercise concurrent decisions, retry/idempotency protection, authorization, source revision pinning, immutable approved data and rollback on audit failure. The sequential browser cycle does not itself simulate simultaneous bank operators.

## Per-feature results

| Feature/scenario | Final result |
| --- | --- |
| Authentication: bootstrap, forced password change and secure session | PASS |
| Geography: full hierarchy and independent second village | PASS |
| Groups: create, edit, activate, deactivate and reactivate | PASS |
| Users and dynamic roles: separate makers, reviewers, Admins, CO and CRP | PASS |
| Members: ten registrations, private contact update, exit/rejoin and history | PASS |
| Bank and branch management | PASS |
| Multiple loans: source terms, schedules and separate Admin activation | PASS |
| Follow-up creation, correction, staff assignment and retained history | PASS |
| Notifications: policy, manual delivery, scheduled enrollment, inbox/read and attempts | PASS |
| Repayment draft cancellation and non-posting boundary | PASS |
| Receipt required, real PNG/PDF scan, return/correct/resubmit and rejection | PASS |
| Payment approval and official ledger posting with independent actors | PASS |
| Full reversal: bank proof, second Admin approval and compensating ledger | PASS |
| Replacement and partial repayments settle the approved schedule exactly | PASS |
| Unapplied funds remain separate and prevent premature closure | PASS |
| Bank reconciliation: preview/import, independent matching, unlink/rematch and zero movement difference | PASS |
| Loan closure: eligibility, real bank PDF, three different staff and final immutable state | PASS |
| Reports, audited CSV exports and scoped dashboard | PASS |
| User activation/deactivation and assisted password recovery | PASS |
| Every implemented workspace loads with a valid record context | PASS |
| English/Tamil, light/dark, responsive layout and no sensitive local storage | PASS |
| Dynamic custom role create, edit, disable and reenable | PASS |
| Byte-exact protected PDF download and rendered PNG preview | PASS |
| Missing CSRF token is denied for an authenticated mutation | PASS |
| Signed-out protected API and logout lifecycle | PASS |
| PWA registration, public-only caching and offline shell | PASS |

## Workspace view coverage

| Workspace | View | Result |
| --- | --- | --- |
| groups | Groups | PASS |
| geography | Geography | PASS |
| members | Members | PASS |
| memberships | Membership history | PASS |
| member-history | Membership history | PASS |
| staff | Assigned staff | PASS |
| banks | Banks | PASS |
| branches | Branches | PASS |
| loans | Loans | PASS |
| terms | Bank terms | PASS |
| schedules | Loan schedules | PASS |
| installments | Schedule installments | PASS |
| settings | Allocation settings | PASS |
| payments | Payments | PASS |
| evidence | Receipt files | PASS |
| revisions | Payment revisions | PASS |
| verification | Verification | PASS |
| approvals | Final approvals | PASS |
| plans | Allocation plans | PASS |
| plan-detail | Allocation plan detail | PASS |
| summary | Financial summary | PASS |
| balances | Installment balances | PASS |
| ledger | Posted payment ledger | PASS |
| reversals | Reversal requests | PASS |
| statements | Bank reconciliation | PASS |
| transactions | Bank transactions | PASS |
| statement-rows | Statement rows | PASS |
| matches | Match history | PASS |
| reconciliation-summary | Reconciliation summary | PASS |
| followups | Follow-ups | PASS |
| followup-history | Follow-up revisions | PASS |
| notifications | Notifications | PASS |
| policy | Reminder policy | PASS |
| runs | Reminder history | PASS |
| reminder-schedules | Scheduled reminders | PASS |
| attempts | Scheduled reminder attempts | PASS |
| closure | Loan closure | PASS |
| users | Users | PASS |
| roles | Roles | PASS |
| assignments | Role assignments | PASS |
| report-loans | Loan report | PASS |
| report-payments | Payment report | PASS |
| group-loans | Loans | PASS |
| loan-payments | Payments | PASS |
| submission-history | Submission history | PASS |
| reversal-proof | Bank evidence | PASS |
| closure-proof | Bank evidence | PASS |
| reconciliation-events | Unmatched internal events | PASS |
| reminder-revisions | Scheduled reminder revisions | PASS |
| reversal-ledger | Reversal ledger | PASS |
| payment-decision | Payment approval decision | PASS |
| loan-approval | Loan activation decision | PASS |

## Sample actors and business records

| Actor | Scope and responsibility |
| --- | --- |
| uat-admin | Organization Admin; setup, bank allocations, statement import and reversal request |
| uat-leader | Group A only; members, loan capture, repayment maker and closure requester |
| uat-assistant | Group A only; independent repayment and closure verification; member contacts hidden |
| uat-final-admin | Organization Admin; independent final posting, reversal and closure decisions |
| uat-reconciler | Organization Admin; independent bank transaction matching |
| uat-co | Group A; follow-up assignment and notification recipient |
| uat-crp | Group B; cross-group access-denial checks |
| uat-recovery | Activation/reset and supplemental custom-role/geographical-scope checks |

Fixtures: one complete geography hierarchy with two villages, two active SHGs, ten members with dated membership history, one bank/branch, three independently approved loans, synthetic receipt PNG/PDF files and a five-row normalized statement. Group A holds two loans to demonstrate independent approval and closure. No real lender formula is implied by these sample schedules.

## Financial cycle and expected balances

| Checkpoint | Approved scheduled unpaid (INR) | Net receipt (INR) | Unapplied (INR) |
| --- | ---: | ---: | ---: |
| Main loan activated | 1000.00 | 0.00 | 0.00 |
| Draft cancelled | 1000.00 | 0.00 | 0.00 |
| Returned/corrected payment rejected | 1000.00 | 0.00 | 0.00 |
| First 400 approved | 600.00 | 400.00 | 0.00 |
| Full 400 reversal approved | 1000.00 | 0.00 | 0.00 |
| Replacement 400 and partial 250 approved | 350.00 | 650.00 | 0.00 |
| Final 350 approved | 0.00 | 1000.00 | 0.00 |
| Secondary loan: receipt 75, allocation 50 | 200.00 | 75.00 | 25.00 |

The main loan retains original gross receipts of INR 1,400, a compensating INR 400 reversal and net receipts/allocations of INR 1,000. Its loan closure leaves the group active. The secondary loan remains active with INR 200 scheduled unpaid and INR 25 unapplied. Group B’s separate INR 125 loan remains unpaid and overdue. Unapplied funds do not clear installments.

The main statement covers four original payment events and one compensating reversal. Independent matching, withdrawal and rematching retain history. Final unmatched bank/internal counts and movement difference are zero. `bankBalanceCertified` remains false: repayment matching is not a certification of lender principal, accrued interest or fees.

## Failures and fixes

| Finding | Cause / correction | Verification |
| --- | --- | --- |
| Filters reloaded the workspace and lost selection | Filter form lacked Angular form-group binding; connected it to its reactive form | Actual inactive bank/branch reactivation plus desktop/mobile regression |
| Manual record-context form could reload instead of opening a workspace | Same missing reactive form binding; connected context form | Desktop/mobile direct-context regression |
| Inactive bank/branch records could not be found for reactivation | Added Include inactive filters and Tamil translation | Actual deactivate/filter/reactivate cycle |
| Group status action offered unsupported DRAFT transition | Restricted mutation choices to ACTIVE/INACTIVE; initial draft state remains readable | Actual active/inactive/reactivate cycle; contract review |
| Completed rejected repayment permanently blocked settled-loan closure | Flyway V20 excludes consistent terminal rejections from pending intake; retains all facts, proof and decisions | Two PostgreSQL integration regressions cover verification/final rejection and continued blocking of corrections; fresh browser closure cycle |
| PDF viewer displayed a broken document despite successful file retrieval | Browser sandbox/plugin restrictions blocked embedded PDFs; PDF review now uses an explicit protected download, with no iframe or plugin and no relaxed CSP | Actual browser download compared byte-for-byte with uploaded PDF; desktop/mobile regression and screenshot review |
| Acceptance driver could not select Angular multi-select values | Angular encodes native option values; driver now resolves actual values and waits for options | Test-driver correction; no product authorization change |
| Acceptance driver could add an extra empty installment row | Driver read DOM count before Angular rendered; waits for exact row count after each add/remove | Test-driver correction; fresh full-cycle rerun |

## Rejected actions that are correct behavior

- `GET /groups/e7f06dde-265b-4ded-8553-f1082fce9312` → 404 (`NOT_FOUND`), as expected for uat-crp.
- `GET /loans/9a167c1d-4762-4f6c-b52b-dbd8ee20e5cb` → 404 (`NOT_FOUND`), as expected for uat-crp.
- `POST /repayment-drafts/6a50397b-b860-4098-bdf9-21cbfa7968d1/submissions` → 400 (`INVALID_REQUEST`), as expected for uat-leader.
- `POST /repayment-submissions/e1d8c9c5-9de5-4004-909e-2076f5fbc621/verification-decisions` → 403 (`SELF_REVIEW_DENIED`), as expected for uat-leader.
- `POST /repayment-submissions/0e268f01-df9a-4d21-b914-823103e62c70/reversal-requests/90eeb58f-fd6b-49c1-902e-7d0bd5b6187e/decisions` → 403 (`INDEPENDENT_ADMIN_REQUIRED`), as expected for uat-admin.
- `POST /loans/9a167c1d-4762-4f6c-b52b-dbd8ee20e5cb/repayment-drafts` → 409 (`LOAN_INTAKE_CLOSED`), as expected for uat-leader.

These denials verify server controls: cross-group access, missing/current receipt requirements, contributor self-review, independent reversal review and new payment intake on closed loans. They are not failed business operations.

## Database and audit inspection

- Original posting batches: 5; reversal batches: 1.
- Unbalanced original batches: 0; unbalanced reversal batches: 0; duplicate approval postings: 0.
- Audit action counts, retained loan states and successful Flyway versions are recorded in the database evidence. No approved entry was edited or deleted by the test.

## Evidence and reproduction

- [Primary machine-readable results](full-cycle-20261207T020221Z/evidence.json).
- [Supplemental browser/security/PWA results](full-cycle-20261207T020221Z/additional-evidence.json).
- [Read-only database verification](full-cycle-20261207T020221Z/database-verification.json).
- [Screenshots and synthetic receipt/statement fixtures](full-cycle-20261207T020221Z/).
- [Isolated test instructions](../../ops/acceptance/README.md).
- [Application workflow guide](../APPLICATION_WORKFLOW.md).

## Remaining release checks and deferred features

- Physical Android/iPhone installation, device PDF-reader handoff and client Tamil banking terminology review still require device/client acceptance. Chromium responsive testing does not certify those devices.
- Production DNS, publicly trusted TLS, secrets, backup restoration, monitoring/alerting and VPS release approval remain deployment acceptance. This local run is not a penetration test, production load test or disaster-recovery drill.
- The disposable test raises login limits for many personas and speeds up reminder polling. Application defaults remain unchanged; default throttling is covered by backend tests rather than the high-limit browser cycle.
- Self-signed TLS errors were ignored only inside disposable browser contexts. No Windows certificate trust was changed.
- Email/SMS, member self-service, offline financial commands, automatic lender calculation/allocation rules, partial reversal, write-offs/discount settlements and PDF/XLSX report exports remain deferred. They are not claimed as tested implemented features.
- Sample bank receipts/letters and confirmations demonstrate the software workflow; genuine bank reconciliation and actual staff independence remain operational responsibilities.


## Saved local application after fixes

Verified at 2026-12-07T02:14:31.162385+00:00: `https://localhost:8443` serves the updated production frontend, login and CSRF both return HTTP 200, backend/PostgreSQL/ClamAV are healthy, and Flyway is at V20.

Existing local record counts at verification: {'users': 2, 'groups': 1, 'members': 1, 'loans': 0}. They matched the pre-update check. No acceptance data was inserted into this saved environment. The disposable test stack and its volumes were removed after preserving the report and fixtures. Refresh the application and sign in again after the backend restart.

[Local verification evidence](full-cycle-20261207T020221Z/local-verification.json).
