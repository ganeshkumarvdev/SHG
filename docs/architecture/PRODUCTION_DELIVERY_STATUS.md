# Production delivery preparation — 2026-12-07

[Deployment and recovery runbook](../../ops/production/README.md) is the operational reference.

## Prepared and verified

- Authenticated key-based SSH to `agent@66.116.250.218` now works; the private key remains encrypted and no password/private key was printed.
- Inspected AlmaLinux 8.10, Compose 2.27.0, Python 3.6.8, host Nginx, existing applications, Docker subnets and free loopback port 18087.
- Added a private-repository-compatible, manually triggered release workflow from `main`, reusable existing CI, tested artifact handoff, pinned action commits, GHCR digest deployment and a restricted SSH-manifest controller. Deployment remains disabled until configured.
- Added a separate production web image/Compose template, maintenance gate, migration/runtime-grant ordering, private secrets and explicit staging/production checks.
- Added coordinated logical database/receipt backup scripts, encrypted Restic upload support, a disabled nightly timer and an isolated restore-drill command. No bucket, off-server credentials or external alert destination is configured.
- Staged the reviewed, SHA-256-verified setup files in the previously empty `/home/agent/SHG`; initialized private staging configuration without starting application containers.

## Validation results

| Check | Result |
| --- | --- |
| Controller failure/security tests on Windows | 8 passed |
| Same tests on actual AlmaLinux/Python 3.6 server | 8 passed |
| Compose production template on actual Compose 2.27 server | Valid configuration; no containers started |
| GitHub workflow lint | Passed with actionlint 1.7.7 |
| Deployment shell scripts | ShellCheck passed |
| Actual disposable production-template runtime | Passed V20, health, secure-cookie forwarding, invalid Host rejection, hidden management and maintenance/recovery |
| Existing HTTPS/browser/PWA integration smoke | Passed after correcting V20 expectation and isolating test subnet |
| Actual GitHub-hosted release | Not run; changes not pushed/activated |
| Encrypted off-server backup and restore drill | Not run; destination and credentials pending |

The existing Personal Assistant containers remained running with the same container IDs. The two existing Nginx virtual-host files were unchanged. SHG status is `release: null`, `mode: staging`, `maintenance: false`. No production business data was created, migrated or restored.

## Operator steps still required

Completed after initial staging: the operator ran `admin-setup.sh`; a trusted SHG certificate was issued, Nginx passed validation, and backup units were installed with the timer still disabled. Independent HTTPS verification succeeded; HTTP 502 is expected before the first release. A GHCR login entry already exists (its credential value was not read); actual package pull access remains to be verified when images are published. The dedicated CI key was restricted and tested: `status` succeeds and arbitrary `whoami` is denied. Password administration remains available with `ssh -o PubkeyAuthentication=no agent@66.116.250.218`.

1. Completed: GitHub API metadata confirms both expected secret names in the existing environment `SHG_DEPLOY_KEY_PASSPHRASE`, and repository variable `SHG_DEPLOY_ENABLED=true`. The deployment job now references that environment. Secret values were not read or displayed.
2. Verify private GHCR pull access during the first release; reauthenticate privately only if the existing registry entry is insufficient.
3. Review/push the repository changes and enter GitHub deployment secrets privately. Enable the deployment variable and run the intentional release workflow.
4. Select/configure off-server storage, retention, alerting and recovery objectives; verify an encrypted backup and isolated restore, then enable scheduling.
5. Upgrade to 8 GB for local ClamAV (or configure a private remote scanner), complete client/device/load acceptance and explicitly enable production mode. Staging never bypasses the mandatory receipt scanner.

The initial backup tooling uses logical dumps plus receipt archives and short API maintenance windows. It is **not** WAL/PITR and does not replace the recommendation to agree a suitably small financial data-loss window before live use. No automatic financial-database rollback is provided.

## First hosted release execution

Published acceptance fixes in `0da2854` and CI/CD configuration in `d7d9052`. [Release run 47769710057](https://github.com/gk1106/SHG/actions/runs/47769710057) passed both reusable verification jobs and private image publishing. Its server deployment failed on a Docker command after enabling SHG maintenance; no release was marked healthy and no database rollback was attempted. Server status remains `release: null`, `mode: staging`, `maintenance: true`.

The original controller suppressed Docker output without retaining a diagnostic copy. A local correction now records both streams privately and exposes safe progress steps. Twelve local controller tests pass, including private-status exclusion, password redaction, refusal to retry a staging database with application records, and a non-destructive empty-database retry. That correction is not yet installed on the server. The operator's read-only container listing confirms only the healthy SHG PostgreSQL container exists; the migration/grant phase has not reached backend startup. A manual `docker compose logs` command lacked its dynamic environment settings; this is separate from the underlying deployment failure. The reviewed operator-only retry/diagnostic commands will load the saved manifest and capture the actual failing command without resetting data.

The operator installed the diagnostic controller and its 12 tests passed on the VPS. The captured migration error was a missing migrator role. A read-only DB login check confirmed the role did not exist; PostgreSQL startup logs showed `Permission denied` when sourcing `10-shg.sh`, followed by skipped initialization after restart. The setup upload's private umask had made the mounted scripts unreadable by container users. The corrected initializer restores public script mode 0644 while retaining private secrets, and 13 controller tests now pass on Windows and Linux. The operator repair completes the skipped role/schema setup in place; no database deletion or restore is needed.
