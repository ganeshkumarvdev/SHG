# NammaSHG frontend progress

Started: 2026-12-06. Plan: [frontendplan.md](frontendplan.md).

## Current status

Release-one Angular source is implemented across 52 business workspaces using 170 backend endpoint/lookup references. These are working forms, lists, histories and decisions against existing controllers, not demo success pages. Automated build, security, browser and real HTTPS/PWA checks pass. **Ready for client UAT; production release acceptance and deployment are not complete.**

The approved logo is a true SVG path tracing of `docs/branding/SHG_sample_design.png`, with its supporting hands retained and no embedded raster image.

## Versions

- Angular core/compiler/router/forms/common/platform-browser/service-worker: 21.2.27.
- Angular CLI/build: 21.2.32; Material/CDK: 21.2.14.
- TypeScript 5.9.3; RxJS 7.8.2; Node development/CI 24.11.1; npm 11.
- Exact dependency versions and lockfile. Compatible patched transitive overrides: tar 8.1.3, glob 15.0.0, minimatch 11.0.10.
- Existing Java 17 / Spring Boot 4.1.2 / JUnit 6 stack preserved.

## Implemented modules

| Area | Implemented behavior | Verification scope |
|---|---|---|
| Branding/design | Approved true SVG logo, light/dark tokens, responsive desktop/mobile controls, aligned financial figures | Production build; browser layouts |
| Localization | English/Tamil toggle, preserved active forms, self-hosted Noto Sans Tamil and license | Desktop/mobile toggle tests; Tamil acceptance review still required |
| Authentication | Login, JSON-CSRF transport, secure cookie integration, password change, reset-token redemption, logout, session expiry | Transport/unit/browser tests; real HTTPS check passed |
| Capabilities | Current-user effective grant endpoint; permission-driven navigation, organization distinctions and expiry filtering | Backend security ITs; frontend restriction tests |
| Dashboard | Scoped portfolio, work queues, approved-schedule balances and receipt totals | Browser contract tests; no fabricated production data |
| Geography/groups | Lists, create/update/status, assigned staff, related group workflows | Route contract check; reviewed group-create browser test |
| Members | Registration, existing member joins, profile/contact updates, membership history and exit | Controller reference checks; contact edits hidden when contacts unavailable |
| Banking | Banks and branches, create/edit/status | Controller reference checks |
| Administration | User creation/activation/deactivation, roles, permission replacement, dated scoped assignments and revocation | Controller reference checks; organization guard hints |
| Loans | Registration, captured bank terms, revisions, schedules/installments, Admin allocation settings, activation/history | Controller reference checks; exact string/row form tests |
| Payment intake | Draft capture/correction/cancellation, receipt upload/security scan/private preview/download, submission/history | Mandatory-proof browser gate, multipart transport test |
| Verification | Source facts/proof/history, independent verification/return/rejection | Own-contributor action suppression test; backend independence ITs |
| Allocation/approval | Manual installment plans and previews, unapplied/advance instructions, independent final Admin decisions | Exact-decimal allocation browser test; backend financial ITs |
| Ledger/reversals | Financial summary/installment balances, posted ledger, full reversal request/evidence/decision and counter-ledger | Controller checks; backend immutable-finance ITs |
| Reconciliation | CSV template/preview/import, rows/transactions/candidates/matching/unlink history, period summary and unmatched events | Controller checks; backend reconciliation ITs |
| Follow-ups | Record/revise, assigned staff, outcome/next date/no-payment observation/history | Controller checks; backend ITs |
| Notifications | Inbox/read, policy/manual delivery, scheduled enrollment/revisions/attempts | Idempotency browser test; backend scheduler ITs |
| Closure | Eligibility blockers, evidence-backed request, independent verification/final Admin decision/history | Controller checks; backend three-actor financial ITs |
| Reports | Scoped loan/payment filters, paged results and audited CSV exports | Controller checks; backend scope/CSV ITs |
| PWA | Manifest, PNG icons, public assets-only cache, install prompt, update notice, offline action disabling | Manifest/cache configuration; real TLS registration/cache/layout check passed |
| Deployment/CI | Optional same-origin Compose/Nginx SPA configuration, CSP, restricted API proxy, pinned GitHub Actions verification/artifacts | Build and local runtime checks; GitHub workflow not remotely executed |

## Verification completed

- Java 17 `backend/mvnw.cmd -B -ntp verify`: **244 tests passed** (45 unit/MVC + 199 PostgreSQL integration), zero failures/errors/skips. Includes two new current-user capability security tests.
- `npm run typecheck --prefix frontend`: passed.
- `npm run contracts --prefix frontend`: **52 workspaces / 170 endpoint and lookup references** match backend controllers.
- `npm test --prefix frontend`: **9 passed**. Exact decimal formatting, CSRF isolation, organization-vs-group authority, form payloads, unknown bank breakdowns and catalogue integrity.
- `npm run e2e --prefix frontend`: **24 passed** across desktop and mobile. Uses explicit synthetic test fixtures, not a production demo mode.
- `npm run build --prefix frontend`: passed. Initial bundle about 302 kB raw / 81 kB estimated transfer; feature workspaces lazy loaded.
- `npm audit --prefix frontend`: **0 vulnerabilities** across runtime and development dependencies.
- Formatting and repository whitespace checks passed before final documentation.
- Generated production HTML has a CSP-safe normal stylesheet link; the artifact validator also checks no authenticated API cache groups and actual PNG icon dimensions.

## Runtime acceptance

The first disposable HTTPS browser run passed login, scoped reads and reviewed group creation, then timed out at service-worker readiness on a self-signed certificate. Only the disposable browser test was changed to tolerate its test certificate and use a bounded readiness wait. Application TLS/session/CSRF policies were not weakened.

The next functional HTTPS/PWA smoke passed. Screenshot review then revealed that the deployed CSP blocked Angular's inline stylesheet `onload` handler: the functional checks had not established visual correctness. Production critical-CSS inlining is now disabled so a normal stylesheet link works with the restrictive script policy. `tools/check-production.mjs` rejects inline event loaders and checks generated PWA/API-cache boundaries and PNG dimensions. A stronger runtime run asserted desktop sidebar positioning, SVG icon size, dashboard grid, mobile fixed navigation, hidden sidebar and the actual dark background before screenshots were accepted; it passed. Final source additionally closes private dialogs on session exit, clears completed command payloads and improves Tamil display matching. All 24 desktop/mobile tests pass, including expiry with an open dialog. The final source passed the combined runtime check (`backend/target-frontend-release-acceptance.log`): authenticated reads, reviewed group write, private receipt quarantine, actual desktop/mobile layouts, Tamil/dark rendering, service-worker activation, manifest/icons, exclusion of API responses from caches and PostgreSQL readiness. The isolated Compose stack, browser and development server were cleaned up.

## Security and financial boundaries

- No credentials, reset grants, permission snapshots, records, receipts or exports in browser storage or API service-worker caches. Only theme/language device preferences are stored.
- No automatic command retries, persisted drafts or offline payment queues. Idempotency keys remain in memory for unchanged uncertain retries.
- Mandatory current-revision CLEAN proof is checked before submission. Scanner clearance does not mean human verification or financial approval.
- Backend scope, version, organization and actor-independence checks remain authoritative for every action. Frontend hints cannot grant access.
- No interest calculation or lender allocation policy invented. Scheduled unpaid is not bank-certified outstanding principal.
- Approved financial sources remain immutable; supported reversals retain compensating ledger history.

## Remaining acceptance and external prerequisites

- Final disposable HTTPS/browser/PWA smoke and screenshot review: completed. Screenshots use only synthetic test records; see [frontend review](docs/frontend/README.md).
- Perform client UAT for all advanced multi-actor workflows, Tamil banking terminology and actual user assignments. A controller contract check is not a successful business acceptance for each workflow.
- Production antivirus acceptance with a real configured ClamAV engine remains external. The combined smoke deliberately checks the scanner-unavailable quarantine gate; backend positive scanner tests use a protocol fixture.
- Verify installation and document preview on physical Android/iPhone Safari devices; desktop Chromium emulation is not physical-device certification.
- Production hostname, trusted TLS, deployment secrets/backup procedures and operator release approval remain deployment work. No production records were created or modified.
- Member self-service, email/SMS, offline financial entry and unfinished backend policies remain deferred as agreed.

## Files and commands

- Application: [frontend/README.md](frontend/README.md).
- Shared security transport: `frontend/src/app/core/api.ts`.
- Business screens/forms: `frontend/src/app/features/workspace/catalog.ts`.
- Browser acceptance: `frontend/e2e/workflows.spec.ts` and `frontend/tools/runtime-smoke.mjs`.
- Same-origin deployment: `compose.frontend.yml` and `ops/nginx/frontend.conf`.
- CI: `.github/workflows/frontend-ci.yml`. Includes the real HTTPS browser runtime check after frontend tests and backend packaging; remote GitHub execution is not claimed.
- Screenshots: [desktop](docs/frontend/screenshots/dashboard-desktop.png), [Tamil/dark mobile](docs/frontend/screenshots/payments-mobile-tamil-dark.png).
- Run full disposable runtime check: `SHG_FRONTEND_SMOKE=true python ops/smoke.py` after frontend build and backend packaging.

No commit, GitHub push or production deployment was performed in this task.

## Persistent local testing environment

Started on the user's request after implementation: `https://localhost:8443`, Compose project `shg-local-testing`, private configuration under `.local/local-testing`, login `local-admin` with mandatory first-login password change. All application permissions were explicitly selected for this isolated local administrator. No business records were seeded. Local HTTPS and temporary administrator authentication were verified without printing the password. PostgreSQL/backend/ClamAV are healthy; the real scanner initialized its signatures. Startup helper: `ops/start-local.ps1`; see frontend README for restart/stop/login instructions. This local test environment is intentionally left running with persistent database/evidence volumes. It is not a production deployment.

## Local development origin correction

The reported CSRF failure was HTTP 421 from the HTTP `127.0.0.1:4200` development origin, whose forwarded Host did not match local Nginx. `npm start` now defaults to HTTPS on localhost, and the development proxy rewrites its upstream Host correctly. Mock browser tests use an explicit HTTP-only test server on port 4300; all 24 pass after the configuration change. Live login remains at `https://localhost:8443` (verified login page and CSRF endpoint both HTTP 200), or `https://localhost:4200` after restarting the development server. No rate-limit data or backend Host/session protections were weakened.

## Creation-form validation correction ? 2026-12-07

The reported request was `POST http://localhost:4200/api/v1/groups`, returning 400; the exact failed payload/response was not supplied, so its specific rejected value is not claimed as confirmed. Inspection found missing frontend constraints matching existing backend rules, and the local database had no villages at the original investigation.

Implemented: group/code/login patterns, Unicode password-length/UTF-8-byte validation, whitespace-required checks, formation-date restriction, registration-reference length, VILLAGE-only choices, missing-village guidance and a specific INVALID_VILLAGE error message. Existing backend validation, authorization and audit rules were retained. Tamil guidance was added. Role creation retains its stricter uppercase code rule.

Verification: 11 frontend unit tests and 30 desktop/mobile browser tests passed; typecheck, formatting, 170 controller-reference checks and production build/artifact checks passed. The disposable HTTPS runtime now creates both a group and a user through the actual UI and confirms their saved records, without request mocking. The full smoke passed and was cleaned up. The user's own data volumes were retained and the local app restarted afterward. No synthetic group/user was inserted into the persistent local testing database.

After restart, the persistent local database contains 1 existing user, 1 existing village and 1 existing group. These are retained user records; the original missing-village observation was from the earlier investigation, not the resumed database state. The original failed request payload/response remains unavailable, so no exact rejected field is asserted. Updated frontend bytes and public CSRF were verified over https://localhost:8443.

## Full-cycle acceptance — 2026-12-07

Completed a separate, disposable real HTTPS business cycle with PostgreSQL and real ClamAV: 21 scenarios, all 52 implemented workspaces, and five supplemental security/document/PWA scenarios. Sample data covers two SHGs, ten members, three independently activated loans, receipt correction/rejection, independent posting, partial payment, full reversal, unapplied funds, bank matching and three-person loan closure. The saved local-testing records were not used for synthetic testing.

Fixed filter/manual-context form submission, inactive bank/branch recovery filters, unsupported group-status choices, broken embedded PDF viewing and terminal rejection blocking loan closure. PDF evidence now uses a protected download; images retain in-app preview. Flyway V20 retains rejected evidence/decisions while excluding consistent completed rejections from pending-intake blockers.

Final checks: 246 backend tests (45 unit/MVC + 201 integration), 11 frontend unit tests, 36 desktop/mobile regressions, typecheck, formatting, 170 endpoint references and production artifact checks passed. Ledger inspection found five balanced original batches, one balanced full reversal and no duplicate submission postings. Current workflow and detailed per-feature evidence: [acceptance report](docs/testing/FULL_CYCLE_ACCEPTANCE_REPORT.md) and [application workflow](docs/APPLICATION_WORKFLOW.md).

This supersedes the earlier local-only scanner acceptance limitation: the full cycle used real ClamAV 1.5.5 and scanned actual PNG/PDF fixtures. Physical-device/client UAT and production deployment/backup acceptance remain open. Email/SMS and other explicitly deferred backend policies remain deferred. No GitHub push or production deployment was performed.
