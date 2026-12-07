# VPS delivery status - 2026-12-07

**Staging is healthy at [shg.gkbuilds.in](https://shg.gkbuilds.in/login).** The [first GitHub release](https://github.com/gk1106/SHG/actions/runs/47769710057) is completed/success after the initial setup repair and failed-job rerun. Backend/frontend verification, private image publishing and deployment now pass.

[Deployment and recovery runbook](../../ops/production/README.md) contains operating instructions.

## Active release

| Item | Verified value |
| --- | --- |
| App commit | `d7d9052934038b1ad7866fdd3ed46600c336d03f` |
| Backend image | `ghcr.io/gk1106/shg-backend@sha256:c746d7e565540b8dc79816ef56a3e45be6414702185da82844a7fdcc83abc1a8` |
| Web image | `ghcr.io/gk1106/shg-web@sha256:d3354a45d844bb8c664535e95e2e97ac855b52fdf39c9fac321b895f85c1833c` |
| Mode / maintenance | `staging` / `false` |
| Controller phase | `release healthy` |
| Public login / CSRF | HTTP 200 over trusted HTTPS |
| Browser | Login form rendered; no JavaScript errors |

The app commit above is the deployed version. Later documentation/controller commits are not automatically application releases. Controller updates use the reviewed administration channel; CI sends only immutable application image manifests.

## Delivered setup

- An intentional **Production release** workflow run from `main` verifies Java 17/backend and Angular/frontend, publishes tested images to private GHCR, then deploys by digest. The VPS never builds source.
- The deployment job uses the existing GitHub environment `SHG_DEPLOY_KEY_PASSPHRASE`, containing both expected secrets. Repository variable `SHG_DEPLOY_ENABLED=true` is configured. Secret values were not read or printed.
- The encrypted CI key permits only `deploy` and `status`. Password administration uses `ssh -o PubkeyAuthentication=no agent@66.116.250.218`.
- Separate `nammashg-prod` project, database, evidence storage, proxy subnet `172.30.90.0/29` and loopback port 18087. Existing Personal Assistant containers/data were preserved. Host Nginx has a separate SHG virtual host and trusted automatically renewed certificate.
- Flyway uses a dedicated migration login, followed by restricted runtime grants. Maintenance gates API requests during upgrades; failures never trigger automatic database rollback or deletion.

## Validation

| Check | Result |
| --- | --- |
| Hosted backend/frontend verification | Passed |
| Hosted image publishing/deployment | Passed |
| Workflow/shell lint | actionlint and ShellCheck passed |
| Current local controller tests | 13 passed on Windows and Linux |
| Operator-installed diagnostic controller | 12 tests passed on AlmaLinux/Python 3.6 |
| Production-template integration | Passed V20, health, secure cookies, Host rejection, hidden management and maintenance/recovery; restrictive script extraction reproduced |
| HTTPS/browser/PWA smoke | Passed with V20 and isolated test subnet |
| Public staging browser | Trusted HTTPS, rendered login, CSRF 200 and no JavaScript errors |

The source initializer now fixes mounted public-script permissions explicitly. Its 13 local tests are distinct from the VPS diagnostic controller's 12 tests; the operator applied the equivalent permission repair directly on the server.

## Initial-deployment incident

Archive extraction under umask 0077 left the PostgreSQL scripts at mode 0600. The postgres container user could not source initialization. PostgreSQL had already initialized storage, restarted and skipped that script, leaving SHG roles absent. The migration password error was a symptom of the missing roles.

The operator restored script mode 0644, completed the skipped role/schema initialization using existing secrets, and ran the guarded empty-staging retry. The database was preserved, not recreated or restored. Updated source initialization and regression coverage prevent recurrence. Command failures are now retained privately; public status exposes only safe progress metadata.

## Remaining operator and go-live steps

1. Create the first Admin if the account store is empty: `cd /home/agent/SHG && python3 control.py bootstrap --full-admin`. Read its temporary password privately, use login `shg-admin`, and change the password immediately. Bootstrap never resets existing users and is not part of routine releases.
2. Select off-server storage, retention, alerting and recovery objectives. Backup scripts/timer units exist, but off-server backups and scheduling are **not enabled**. Verify a real encrypted backup and isolated restore before enabling the timer.
3. Upgrade to 8 GB for local ClamAV or configure a private remote scanner. Staging does not bypass mandatory receipt scanning; an unavailable scanner leaves proof quarantined and blocks submission.
4. Complete device/client/load acceptance and explicitly enable production mode after its scanner, TLS, backup and restore gates pass.

The initial backup implementation uses coordinated logical dumps plus receipt archives and short API maintenance windows. It is **not WAL/PITR** and does not replace agreement on an acceptable financial data-loss window. This staging release does not claim production financial readiness or verified off-server recovery.
