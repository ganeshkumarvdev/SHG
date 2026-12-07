# NammaSHG frontend

Angular 21 standalone application for the existing Java 17 / Spring Boot 4 backend. Approved SVG branding, responsive desktop/mobile layouts, light/dark preferences, English/Tamil UI, secure cookie sessions and online-only PWA assets.

## Windows local testing

From the repository root, run:

```powershell
.\ops\start-local.ps1
```

This starts the isolated persistent `shg-local-testing` Compose project, prepares private local credentials/TLS, creates `local-admin` only if its account register is empty, and starts ClamAV for mandatory receipt scanning. It retains existing accounts and financial records. Default startup uses existing builds; use `-Rebuild` after source changes. Use `-NoScanner` only when testing without receipt submission; unscanned evidence remains quarantined.

Open **https://localhost:8443** on this computer. The local certificate is self-signed; the browser may require Advanced / Proceed. This is a loopback-only development URL, not a phone/LAN address. PWA installation/service-worker testing requires trusting this local certificate; accepting a browser warning alone may not be enough. The generated local certificate lasts two days; credentials/database are retained separately.

Initial login: `local-admin`. Read its generated temporary password locally, without posting it to chat:

```powershell
Get-Content .local/local-testing/bootstrap_password
```

First sign-in requires a new password (at least 12 characters, maximum 72 UTF-8 bytes). After changing it, use your new password rather than the bootstrap file. Start by creating geography, groups, banks/branches and loan records. Use different authorized staff accounts for recording, verification and final approval; self-approval remains blocked during local testing.

To stop without deleting data:

```powershell
docker compose -p shg-local-testing -f compose.yml -f compose.frontend.yml stop
```

Run the start script again to resume. Do not use `down --volumes` if you want to keep your records.

## Run

Use Node 24 (the development environment is 24.11.1) and npm 11. Dependencies are exactly pinned with a lockfile.

```sh
npm ci --prefix frontend
npm run start --prefix frontend
```

Development now defaults to **https://localhost:4200** and proxies `/api` to `https://localhost:8443`, rewriting the upstream Host to match the local Nginx server. Accept the development certificate as needed. Restart an already-running Angular server after changing these settings. Do not use `http://127.0.0.1:4200` for real login: that HTTP origin cannot support the backend's Secure `__Host-SHGSESSION` cookie.

For normal local testing, use the complete same-origin app at **https://localhost:8443**. `start:http` is reserved for isolated mocked browser tests on port 4300, not live authentication. No demo login or production fixtures are bundled.

```sh
npm run build --prefix frontend
docker compose -f compose.yml -f compose.frontend.yml up -d nginx
```

The existing local preparation, migration/bootstrap and TLS procedures in `ops/` still apply. Open `https://localhost:8443`. Production deployments need their own hostname, trusted certificate and corresponding Nginx/backend trusted-proxy settings; these local settings are not a production domain configuration.

## Verify

```sh
npm run typecheck --prefix frontend
npm test --prefix frontend
npm run build --prefix frontend
npm run e2e --prefix frontend
npm audit --prefix frontend
```

Browser component-contract tests use labelled synthetic data exclusively in `e2e/`. Windows uses installed Chrome; Linux CI installs Chromium with Playwright. Test reports are not production assets.

`SHG_FRONTEND_SMOKE=true python ops/smoke.py` additionally mounts the built app and runs browser acceptance against a disposable HTTPS/PostgreSQL stack. It never targets an existing database. See `planfinishfrontend.md` for actual verified results and outstanding acceptance.

## Boundaries

- Server capabilities drive navigation; group access and actor independence are rechecked by the backend. The capability endpoint is a navigation hint, never a resource authorization substitute.
- Money is an exact decimal string. No client interest or official balance arithmetic is performed.
- Mandatory CLEAN receipt files precede submission. File-security scanning, staff verification and final Admin approval are distinct.
- Mutation dialogs review payloads before confirmation. Idempotency keys survive unchanged retries in memory; commands are never automatically retried or persisted.
- Only device theme/language preferences enter localStorage. Authenticated JSON, receipts, tokens and exports are not stored there or cached by the service worker.
- Public app assets are cached for installation. Financial work requires a live connection; there is no offline queue.
- Tamil font files are self-hosted under `public/fonts` with their OFL license. Bank-supplied text and staff-authored records retain their source language.
- Feature forms and endpoint metadata live in `src/app/features/workspace/catalog.ts`, separate from reusable presentation, transport and form serialization. No raw JSON editor is exposed to users.
- Deferred backend policies, Member self-service and email/SMS remain outside release one.

## Current verification

Production build/artifact checks, 11 unit tests, 30 desktop/mobile browser tests and the real styled HTTPS/PostgreSQL smoke pass. The accompanying backend verification passes 244 tests. The full npm audit reports zero vulnerabilities at handoff. [Screenshots and review](../docs/frontend/README.md) use synthetic acceptance data only. Client UAT, real antivirus-engine acceptance, physical-device install checks and production deployment remain release checks.

## Group and user creation

Both are implemented. Creation forms now check the existing backend rules before sending requests:

- Create an area of type **VILLAGE** in Geography before creating a group. The group village picker excludes states, districts, blocks and panchayats.
- Group codes must contain 2-60 letters/numbers/underscores/hyphens, start with a letter or number, and contain no spaces. Group names may contain spaces. Formation dates cannot be in the future. A reason is required for the audit history.
- New user logins must contain 3-150 characters, start with a letter or number, contain no spaces and use only letters/numbers plus `. _ @ + -`. Temporary passwords need at least 12 Unicode characters and at most 72 UTF-8 bytes. A reason is required.
- New users must change their temporary password on first login. Assign their roles/scopes explicitly afterward; creating an account does not automatically give it group access.

If a 400 persists, collect the request URL, non-secret payload fields and Response JSON. Never share temporary passwords, cookies or CSRF tokens.
