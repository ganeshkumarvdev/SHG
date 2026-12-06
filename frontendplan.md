# SHG frontend implementation plan

Created: 2026-12-06.
Status: release-one frontend implementation and automated verification completed; client UAT and production release acceptance remain. See planfinishfrontend.md for actual evidence.

## 1. Approved direction and version decision

Build one responsive web application and installable mobile PWA in a separate `frontend/` project. Use Angular **21 LTS**, as explicitly approved by the user on 2026-12-06. This supersedes the BRD's Angular 20 restriction for frontend implementation only. Preserve the original BRD and the Java 17 / Spring Boot 4 / JUnit 6 backend stack.

At scaffolding, resolve the latest stable 21.x maintenance releases from official/package metadata, verify security advisories and peer dependencies, then pin exact versions and commit a lockfile. Do not use an unqualified `latest` command that could install Angular 22 or a later major. Core/CLI, Material/CDK and service-worker tooling must be compatible Angular 21 versions. Pin a supported Node.js release; Angular 21 currently requires TypeScript >=5.9 <6.0 and supports RxJS ^6.5.3 or ^7.4.0. Reverify these constraints before installation.

References checked during planning:

- [Angular release/support policy](https://angular.dev/reference/releases)
- [Angular compatibility matrix](https://angular.dev/reference/versions)
- [Angular PWA setup](https://angular.dev/ecosystem/service-workers/getting-started)
- [WCAG contrast guidance](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html)
- [Noto Sans Tamil](https://notofonts.github.io/noto-docs/specimen/NotoSansTamil/)

## 2. Confirmed release-one decisions

Confirmed by the user on 2026-12-06:

| Decision | Confirmed requirement |
|---|---|
| Release scope | Complete the frontend for currently implemented backend workflows; keep unsupported backend features and Member self-service deferred |
| Product name | **NammaSHG** |
| Logo | Simple group of women holding hands; clearly recognizable people, not an abstract bell/paw-shaped mark |
| Connectivity | Online-only release; no offline financial workspace or queued actions |
| Languages | English initially, with a Tamil toggle |
| Themes | Both light and dark, with a visible toggle |
| Visual quality | Restrained banking-application design: structured layouts, clear typography, readable figures, minimal decoration |

No email/SMS flows are included. Do not create mock success paths for deferred backend functionality. Tamil identity is expressed through the NammaSHG name and Tamil interface; the logo remains a simple, legible women-led group symbol.

## 3. Design system

Use the installed `frontend-design` skill's Swiss anchor: white/neutral surfaces, deep blue as the single brand accent, clear sans typography, hairline dividers, left-aligned structure and aligned financial numerals. Use semantic status colours only for actual business states.

| Token | Value/direction |
|---|---|
| Primary | #002FA7 |
| Page background | #F7F7F8 |
| Working surface | #FFFFFF |
| Primary text | #182230 |
| Secondary text | #5D6678 |
| Dividers | #D9DFE8 |
| English type | Helvetica Neue, Helvetica, Arial, sans-serif |
| Tamil type | Self-hosted Noto Sans Tamil with appropriate fallback |
| Body type | About 16px, comfortable line height; verify Tamil readability separately |
| Mobile controls | Aim for at least 48px touch areas |

Check actual colour pairs and interactive states against WCAG 2.2 AA. Include visible keyboard focus, meaningful labels, keyboard operation, text alternatives and status text/icons alongside colours. Use a consistent real SVG icon set, not Unicode substitutes. Respect reduced-motion settings. No invented people, balances, transactions or analytics presented as live data.

Light/dark themes must both meet accessibility targets. Dark tokens: page #101820, surface #17232F, text #F3F6FA, secondary text #B2BECC, divider #35495E, action/focus #8CAEFF. Use a legible dark foreground on pale action buttons. Keep financial statuses distinct with text and icons. User requirements for a usable dark theme take precedence over the light-only examples in the design skill. Avoid ornamental gradients, glass panels, oversized marketing headings, decorative charts, excessive cards and stock imagery on financial working screens.

Language and theme controls must preserve active form state. Persist only whitelisted, non-sensitive locale/theme preferences on the device; never credentials, permission snapshots, financial records or document bytes. Cross-device preference synchronization requires a suitable backend contract and is not claimed here.

Brand assets and the review board are in `docs/branding/`. The current mark is a true SVG contour tracing of the user-supplied group-and-supporting-hands artwork; the earlier redrawn concepts were rejected. Reuse the reviewed SVG files rather than generating unrelated icons.

The signature workflow element is a repayment timeline: Draft -> Submitted -> Verified -> Admin approved. Receipt upload/security scanning is shown separately from human verification and final financial approval. Dashboard emphasis is actionable work, with real backend metrics and honest empty/loading/error states.

Desktop: sidebar, contextual toolbar, group selection where appropriate, searchable paged tables and side-by-side payment/proof review. Mobile: permission-aware bottom navigation, record cards, filter drawers, full-screen document previews and reachable primary actions. Adapt the information structure rather than shrinking desktop tables.

## 4. Frontend architecture

- Standalone Angular components and lazy-loaded routes by business feature.
- Strict TypeScript and typed reactive forms.
- Angular Material/CDK for interaction primitives with the approved custom theme.
- CSS/SCSS design tokens, consistent spacing and reusable accessible controls.
- Signals for local/feature UI state; RxJS for asynchronous HTTP workflows. Avoid adding a global state library without a demonstrated need.
- Typed API contracts and feature services; no JPA/backend internals in product screens.
- Central HTTP error handling, CSRF/session handling, loading states and version-conflict recovery.
- Keep financial decimal strings exact; never use binary floating-point arithmetic to calculate official balances or interest.
- Same-origin frontend/static assets and `/api/v1` reverse proxy through Nginx.

Proposed layout:

```text
frontend/src/app/
  core/          # session, capabilities, API transport, security, configuration
  layout/        # desktop/mobile shell and navigation
  shared/        # accessible controls, money/date presentation, proof viewer
  features/
    authentication/
    dashboard/
    geography/
    groups/
    members/
    banking/
    loans/
    repayments/
    verification/
    approvals/
    reversals/
    reconciliation/
    followups/
    notifications/
    closure/
    reports/
    administration/
```

Create subdivisions only when justified by actual feature code. Avoid empty abstraction layers.

## 5. Backend integration boundary

Read current controllers and authoritative `backend/*.md` contracts when implementing each feature; older historical paragraphs may be superseded by newer increments. Preserve existing uncommitted backend/user work. No financial rule, permission or success response may be fabricated in the UI.

Known integration gap: `/api/v1/auth/me` currently returns identity/login/password-change status but not effective capabilities. Add a narrowly scoped, read-only current-user capability contract for permission-aware navigation as an explicit integration task. It must use current effective grants and must not expose other users' roles, grant broad access or rely on role names. Resource/action eligibility and independence remain server-authoritative; a global capability alone never proves access to a particular group or decision.

If a required action contract is absent, record the gap and distinguish it from implemented behavior. Do not create fake production endpoints, silently replace server workflows with local data, or restart deferred financial policy work. Temporary developer fixtures must be clearly labelled and excluded from production builds.

## 6. Module completion scope

| Module | Required frontend behavior |
|---|---|
| Authentication | Login, initial password change, logout, session expiry and assisted recovery redemption |
| Shell/localization | Responsive navigation, current-user context, English/Tamil switching, proper INR/date display |
| Dashboard | Current scoped group/loan metrics, scheduled-unpaid and workflow counts with correct labels |
| Geography | Existing geography hierarchy administration and selection |
| Groups | Scoped list/detail, creation/update/status actions and staff assignments supported by APIs |
| Members | Person/member and effective membership flows; contact fields only with contact-view permission |
| Banks/branches | Existing bank/branch master administration |
| Loans | Registration, bank terms, schedule capture/history, allocation-mode settings and Admin activation |
| Repayment intake | Exact amount/date capture, allowed corrections/cancellation, mandatory private proof, scanning, submission and history |
| Verification | Scoped review queue, source/proof review, independent verify/return/reject with reasons |
| Allocation/final approval | Existing manual plans, partial/unapplied/advance presentation and independent Admin-only final decisions |
| Ledger/reversals | Official posted/net projections and existing two-Admin full reversal workflow with required evidence |
| Bank reconciliation | Normalized CSV preview/import, source rows, candidate matching, unlink/history and unmatched summaries |
| Follow-ups | Existing loan-linked contact records, staff assignment, outcomes, next-contact dates and retained revisions |
| Notifications | Inbox/read state, policy configuration, explicit schedule enrolment and attempt history supported by backend |
| Loan closure | Eligibility blockers, requester evidence, independent verifier and final Admin decision; preserve three-person separation |
| Reports | Existing loan/payment filters, paged results and audited CSV exports |
| Administration | Users/activation, dynamic roles/permissions/scoped assignments and assisted recovery issuance/revocation |

Menus and actions must follow capabilities, scope, current lifecycle and contribution/independence rules. Member self-service is not implied by the existence of member administration. Unless the user chooses otherwise, defer it until suitable personal-access APIs are ready.

## 7. Financial and security UX

- Secure HttpOnly-cookie sessions; do not introduce JWT/localStorage credential storage.
- Fetch the backend's JSON CSRF token and send its configured header on same-origin unsafe API requests. Refresh it after relevant session transitions; do not assume Angular's default cookie-token interceptor matches this backend.
- No secrets, private receipt bytes or authenticated financial records persisted in browser storage or service-worker data caches.
- Show scheduled unpaid amounts as such; never label them bank-certified principal/outstanding balances.
- Preserve null/unavailable approved balances for draft loans rather than showing zero.
- Preserve original/verified facts and display immutable approved/reversed history accurately.
- Enforce mandatory proof and separate QUARANTINED/CLEAN/REJECTED scanning states from payment verification.
- Use the backend's idempotency contract for supported commands and recover uncertain responses without issuing duplicate payments.
- Handle 401/403/404/409/413/429 and scanner unavailability meaningfully without exposing raw exceptions.
- Recheck/refetch current versions and facts before retrying conflicted changes. Do not silently overwrite another user's update.
- No automatic financial-command retries, interest calculations, account activation, self-approval or closure based on zero alone.

## 8. Confirmed online-only PWA policy for release one

Provide a manifest, appropriate icons, install guidance, HTTPS service-worker registration, version-update handling and an explicit connection indicator. Verify Android Chrome, iPhone Safari and desktop browser behavior; do not promise identical install prompts across platforms.

The application requires connectivity; do not advertise an offline workspace. Cache only public application assets, translations and self-hosted fonts for loading/install performance. Exclude `/api`, authenticated JSON, receipts, bank documents and exports from service-worker caching. Offline screens must clearly explain unavailable server data, never show fabricated zeros or imply that a financial action succeeded. Do not queue payments/uploads/approvals in background sync. Preserve an interrupted form in memory where safe and warn before navigation; offline persistent drafts require a separate approved design.

## 9. Implementation milestones

1. Record the confirmed decisions and branding; maintain `planfinishfrontend.md` from the branding implementation start, then verify/install pinned Angular 21 tooling.
2. Establish design tokens and representative desktop dashboard/mobile loan/mobile payment screens, using real API data when available and clearly labelled development fixtures otherwise.
3. Complete responsive shell, localization, authentication, CSRF and the minimal capability integration.
4. Implement geography, group/member, bank/branch and user/role/assignment administration.
5. Implement loan registration, captured terms/schedules/settings and Admin activation.
6. Complete the full receipt -> submission -> verification -> allocation -> final approval -> ledger journey.
7. Implement full reversals, bank reconciliation, follow-ups and notification/schedule administration.
8. Implement formal loan closure, existing reports/CSV exports and assisted account recovery management.
9. Complete PWA behavior, responsive/accessibility/error-state QA and production static/proxy configuration.
10. Run release acceptance, document verified outcomes, list remaining external prerequisites and prepare the handoff.

Work may be organized into smaller checkpoints internally, but do not require repeated user “next” instructions for already authorized milestones.

## 10. Validation and definition of done

- Production build, type checks and appropriate lint/component tests pass.
- API/contract tests cover session/CSRF transitions, capability/scope restrictions and critical financial status/error handling.
- Browser end-to-end checks cover normal login, required password change, loan creation/activation, proof upload/scan/submit, independent verification and final approval.
- Exercise valid distinct staff accounts; do not bypass backend rules to make demos succeed.
- Verify reversal, reconciliation, closure blockers/approval, CSV downloads and recovery flows where the test environment supplies prerequisites.
- Test desktop, tablet and narrow mobile layouts, keyboard/focus behavior, labels, contrast, Tamil overflow and decimal formatting.
- Verify PWA manifest/install behavior, update handling, offline messaging and absence of sensitive API data in application caches/storage.
- Verify empty, forbidden, expired-session, stale-version, missing-evidence, scanner-unavailable and network-failure states.
- Use disposable synthetic accounts/data for destructive/financial acceptance tests. Do not alter production records or send external messages.
- Run appropriate backend tests for any integration change; preserve all existing backend behavior.
- Real antivirus, verified email/SMS delivery and broader production acceptance are not automatically completed by frontend tests.

Completion means the agreed, supported modules work against real backend contracts and have evidence in the progress checklist. Compilation, a visual mockup, a passing subset, or a skeleton page alone does not mean a module is finished.

## 11. Deferred scope

Do not implement partial settlements/write-offs, automatic lender allocation, refunds/unapplied disposition, loan reopening, formal group closure, Member personal dashboards, PDF/XLSX exports or unimplemented report types as if their backend workflows exist. Email/SMS remain outside the current release. Track rather than conceal new backend gaps.

## 12. Execution and progress contract

One explicit start instruction can authorize the entire agreed scope. Continue through implementation, integration, tests and fixes autonomously; report meaningful progress and ask only for genuinely missing requirements or blocked external access. Do not promise every module can be completed within one chat response or declare completion while required work remains.

At implementation start, create `planfinishfrontend.md` with:

- A link to this plan and the final decision/version record.
- A checklist for every agreed milestone/module.
- Status per item: not started, in progress, implemented, verified, blocked or deferred.
- Actual commands/test results and environment limitations.
- API gaps, external dependencies, remaining work and next executable step.

Keep the progress file accurate throughout the work; checked/verified items need evidence. Distinguish branding work from Angular scaffolding and functional implementation; do not mark application modules complete because assets exist.

Suggested instruction for the remaining application implementation:

> Start the complete frontend using frontendplan.md and my confirmed answers. Create planfinishfrontend.md, implement every agreed module against the backend, run the required checks, and keep working without waiting for repeated next commands. Record any genuine blockers and do not mark unfinished work complete.
