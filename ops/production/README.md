# NammaSHG VPS delivery and backup runbook

Target: private repository `gk1106/SHG`, AlmaLinux 8.10, host Nginx/Certbot, `/home/agent/SHG`, SSH `agent@66.116.250.218`. The server already hosts Personal Assistant; this configuration does not reuse its containers, database, network or published port.

## What is prepared

- Existing PR/main CI remains. The new **Production release** workflow is an intentional one-click release from `main`: both reusable verification workflows must pass before publishing the exact tested JAR/frontend as private GHCR images.
- Release images use commit tags for traceability and **digests for deployment**. The VPS never builds source and needs no private Git clone. Public runtime base images remain pinned.
- Deploy is disabled until repository variable `SHG_DEPLOY_ENABLED=true` is set. Other branches cannot publish/deploy through this workflow. The deployment job uses the existing GitHub environment named `SHG_DEPLOY_KEY_PASSPHRASE`, where the operator stored both secrets. Private-environment availability and protection rules follow this repository's GitHub plan/settings.
- The dedicated encrypted SSH key is loaded through a private askpass process on the ephemeral hosted runner. Host-key checking is mandatory. A forced server command accepts only `deploy` or `status`; CI sends a bounded JSON manifest, not shell commands, scripts or Compose configuration.
- Compose project `nammashg-prod` uses its own PostgreSQL, private evidence files and `172.30.90.0/29` proxy network. Only the web container binds to **127.0.0.1:18087**. The existing host Nginx terminates trusted HTTPS for `shg.gkbuilds.in`.
- Flyway runs with a migration login, then reviewed runtime grants are applied. Runtime has no schema-owner access. Maintenance blocks API requests during backups/migrations; health remains readable. Failed upgrades keep maintenance enabled and retain previous release metadata. There is no automatic database restore, destructive migration reversal or Docker prune.

This is controlled single-instance delivery, **not zero-downtime deployment**. Allow a short maintenance window for coordinated backups and Java startup. Application deployments invalidate current in-memory sessions; users sign in again. Nightly backups keep the backend running and preserve sessions.

## Current server capacity

Inspected: 2 CPU cores, approximately 3.6 GiB usable RAM, no swap, Docker 26.1.3, Compose 2.27.0, Python 3.6.8, SELinux disabled, existing host Nginx and Certbot. Port 18087 and subnet 172.30.90.0/29 had no conflicts at inspection. These must be rechecked if other apps are added.

Default mode is **staging**. No local ClamAV is started on the 4 GB host, and no unavailable scanner is bypassed: uploaded proof stays quarantined and cannot support payment submission. Use only synthetic data until the production gates pass. A private remote scanner can be configured; local ClamAV production mode requires the planned 8 GB upgrade. Do not disable receipt security to save memory. Builds/tests run on GitHub-hosted runners, never on this shared VPS.

## 1. Stage the reviewed server files

The server directory contains the installed layout below, not an application source checkout:

```text
/home/agent/SHG/
  compose.yml
  control.py
  ssh-entrypoint.py
  restrict-key.py
  test_control.py
  restore-check.py
  deploy-key.pub              # Public key only
  permissions.txt             # Reviewed server permission catalog
  host-http.conf
  admin-setup.sh
  nammashg-backup.service
  nammashg-backup.timer
  postgres/init.sh
  postgres/grant-runtime.sh
  shared/                     # Never committed or shipped in images
    config.json
    secrets/
    database/
    evidence/
    control/maintenance
    current.json
    previous.json
```

Before any container is started, `python3 control.py initialize` creates private configuration and cryptographically random secrets, preserving existing values. Secrets are read-only files under a host-private mode-0700 parent, allowing non-root containers to read only the individual mounted files.

## 2. One-time administrator setup

Log in normally using your password (force password authentication once the CI key is restricted):

```bash
ssh -o PubkeyAuthentication=no agent@66.116.250.218
cd /home/agent/SHG
sh admin-setup.sh
```

The script requires the server's sudo password **in your terminal**. It creates the private evidence directory with UID/GID 10001, installs only the new SHG virtual host after refusing to overwrite an existing SHG file, validates Nginx, gracefully reloads it, and invokes your existing Certbot for this hostname. Answer Certbot's email/terms prompts locally. It installs, but does not enable, the backup timer. It does not stop existing applications or launch SHG containers. If Certbot fails, inspect its result and rerun Certbot directly after correction; the installer intentionally refuses to overwrite the partial virtual host.

Verify that `https://shg.gkbuilds.in` has the correct trusted certificate. Before the initial app release, a 502 from its empty upstream is expected; another application's page or a certificate mismatch is not.

## 3. Private container-registry pull access

On the VPS, authenticate once using a GitHub **classic PAT with read:packages only**, restricted to the necessary private packages/account and an agreed expiry. GitHub Actions publishing uses its built-in `GITHUB_TOKEN`, not this PAT.

```bash
docker login ghcr.io -u gk1106
```

Paste the token at the password prompt, never into a command argument, chat or repository. Verify `~/.docker/config.json` is mode 0600 and protect the token separately. Do not give the VPS a repository write token. Registry access is checked before stopping the running release; expired credentials should fail deployment without changing the app.

## 4. Restrict the dedicated CI key

After verifying the staged scripts and public-key fingerprint:

```bash
cd /home/agent/SHG
python3 restrict-key.py
```

This changes only the matching dedicated public-key entries to a forced command with forwarding/PTY restrictions and retains a private backup of authorized_keys. It does not disable password login or modify other public keys. Normal password administration should use `ssh -o PubkeyAuthentication=no ...`, because the loaded CI key no longer permits an interactive shell.

From Windows, the allowed read-only test becomes:

```powershell
ssh -i "$env:USERPROFILE\.ssh\nammashg_deploy" -o BatchMode=yes agent@66.116.250.218 status
```

`whoami`, SCP and an arbitrary shell command are deliberately denied by this key after restriction. Changes to the reviewed server controller/Compose configuration require the trusted interactive administration channel, not a CI manifest.

## 5. GitHub settings and first release

The operator has already stored both secrets in **Settings → Environments → SHG_DEPLOY_KEY_PASSPHRASE**. The release job explicitly references that existing environment; there is no need to duplicate or reveal secret values. For future rotation, update these environment secrets:

| Secret | Value supplied privately |
| --- | --- |
| `SHG_DEPLOY_SSH_KEY` | Complete contents of the dedicated Windows private key file, including BEGIN/END lines |
| `SHG_DEPLOY_KEY_PASSPHRASE` | Its passphrase |

Add repository variable `SHG_DEPLOY_ENABLED` = `true` only after the server setup is complete. The public host-key pin is committed in `ops/production/known_hosts`; `SHG_DEPLOY_KNOWN_HOSTS` can explicitly override it after a verified key rotation. Never replace host verification with StrictHostKeyChecking=no or an unverified ssh-keyscan during deployment.

Repository Actions must permit the workflow's `packages:write` job permission. Ensure both new GHCR packages remain **private** and grant the VPS account read access. No secret values should be printed or pasted into chat.

Open **Actions → Production release → Run workflow → main**. Tests run first, images are published, and the server pulls the exact digests. GitHub status/logs show failures. Existing application data remains in `shared/`; a routine release does not import/export a database manually, replace volumes or rerun bootstrap. Hosted execution is not claimed until this workflow is actually pushed and run.

For the very first empty account store, run interactively on the VPS:

```bash
cd /home/agent/SHG
python3 control.py bootstrap --full-admin
```

`--full-admin` explicitly selects the reviewed application permission catalog. Without it, normal narrow bootstrap defaults remain. Read `shared/secrets/bootstrap_password` privately on the server, use login `shg-admin`, and immediately change the temporary password. Do not put the password in CI output. Bootstrap fails against an initialized account store; it never resets existing users.

## 6. Automated coordinated backups

Initial implementation: **logical PostgreSQL backup plus a private receipt archive**, encrypted and uploaded using Restic. This is **not pgBackRest, WAL archiving or point-in-time recovery**. Nightly scheduling implies up to approximately a day of data loss; that policy requires explicit acceptance. For stricter financial recovery objectives, implement PostgreSQL base backups/WAL archiving and coordinated evidence recovery before live use. The earlier PITR recommendation remains the preferred production target.

The backup controller enables the API maintenance marker, drains in-flight HTTP work for 65 seconds, exports PostgreSQL in custom format, archives private evidence through a read-only/no-network helper, records archive hashes and exact image digests, and includes the necessary database recovery passwords. It uploads to an encrypted off-server Restic repository and runs repository metadata checks. Only after success is its exact private plaintext export directory removed. A failed upload preserves the private export, records no false success and fails the job. Database/evidence live directories are never removed.

Off-server storage has not been supplied yet. No bucket is created, no backup credentials are fabricated and no schedule is enabled. After choosing storage:

1. Install a reviewed Restic binary using an approved AlmaLinux-compatible package/release; verify its version/signature. Do not change the existing server's repositories blindly.
2. Copy the example to `shared/backup-environment.json` (mode 0600) and set real S3 endpoint, bucket and narrowly scoped storage credentials **privately on the VPS**. Its encryption password is `shared/secrets/restic_password`; keep an independent offline recovery copy. Losing this key makes backups unusable.
3. Initialize the dedicated Restic repository explicitly, using the configured environment. Do not initialize/overwrite another application's repository. Example using Python, without exposing credentials:

```bash
cd /home/agent/SHG
python3 -c 'import control; control.execute(["restic", "init"], environment=control.backup_environment()); print("Repository initialized")'
python3 control.py backup
```

4. Choose retention and data-loss/recovery-time objectives. The controller does not silently prune financial backups; configure reviewed retention separately. Restic metadata checking is not a substitute for restoring the data.
5. Run the isolated restore drill below, then enable scheduling:

```bash
sudo systemctl enable --now nammashg-backup.timer
systemctl list-timers nammashg-backup.timer
sudo journalctl -u nammashg-backup.service --since today
```

The timer runs at 02:30 **server-local timezone**, with a small randomized delay. Confirm that timezone and window. Adjust the timer and `backupIntervalHours` together if the accepted policy changes. Configure an independent uptime/backup-age alert channel; journal entries alone do not notify an operator, and external alerts are not activated by these files.

## 7. Restore drill and recovery

### Existing Admin account credential recovery

When no authorized web administrator can recover an existing Admin, the VPS operator may run the reviewed `recover-admin.py` locally. This is separate from database restoration and from `bootstrap`, which intentionally refuses a nonempty account store.

Copy the helper from this repository to `/home/agent/SHG/recover-admin.py` using the operator's normal password-authenticated SSH/SCP path. The restricted CI key cannot upload files or run this command. On the VPS:

```bash
cd /home/agent/SHG
python3 recover-admin.py
```

Use AlmaLinux 8's Python 3 and Docker access to the existing `nammashg-prod-backend-1` container/image. No host bcrypt module, JDK or package installation is needed. The helper copies the deployed application archive into a private temporary directory, extracts its Spring Security crypto library and removes that archive. It runs the embedded Java 17 helper in the same local backend image with no network, a read-only filesystem, an unprivileged user, no capabilities, a 128 MiB memory limit and container logging disabled. Only public helper code and the crypto library are mounted; SELinux labeling applies only to that temporary directory. The password is passed through stdin and the bcrypt hash is captured in memory. No application or database secret file is read.

Enter the existing Admin login, a non-secret incident reason and a new temporary password twice, then type `RECOVER` to confirm the displayed operation. Never put a password in shell arguments, chat, CI variables or a SQL snippet. The script validates bcrypt cost 12 compatibility and sends only the hash through psql stdin. It does not install an extension, change schema, alter permissions, activate disabled users or touch financial records. The adjacent `RecoveryPasswordHasher.java` is the source of the embedded class, compiled with `javac --release 17` against the deployed crypto library. Changing that source requires rebuilding the embedded class.

The target must already be active and have an effective organization assignment granting `ROLE_MANAGE`. Under the privileged-write lock, the credential, password-change flag and authorization/record versions update atomically with an `ADMIN_OPERATOR_RECOVERY` audit entry. Its actor is NULL because this is a server operator action, not an authenticated application user; the local operator and previous non-secret account versions are retained. Old sessions and outstanding target/issuer reset grants become unusable through version checks. No application restart is needed.

Sign in with the new temporary password and complete the required password change. Do not reuse a password exposed during the incident. If the helper cannot confirm success, inspect account state and the operator audit before retrying; do not rerun bootstrap or reset the database. This changes credentials only; missing role permissions need a separate reviewed correction after access is restored.

Verification on 7 December 2026 used the backend Java 17 runtime image and its own Spring crypto library without host bcrypt, plus a disposable PostgreSQL 17 database with every application migration. Checks covered bcrypt compatibility, forced password change, version/session invalidation, retained role grants, operator audit, quoted reasons, atomic rollback on audit failure, and rejection of missing/inactive/non-organization-admin targets. No VPS customer data was used. The superseded host-crypt implementation refused to run on the target AlmaLinux build; that refusal made no database changes.

List snapshots through the configured Restic environment and select an explicit ID, then run:

```bash
cd /home/agent/SHG
python3 restore-check.py SNAPSHOT_ID
```

The drill restores to a private recovery directory and a random `shg-restore-check-*` PostgreSQL container/volume with **no network and no published ports**. It checks archive hashes, restores SQL, checks balanced original/reversal batches, and compares every repayment/reversal/closure evidence file with its database hash. It records aggregate results only, then removes the exact disposable container/volume and successful plaintext recovery directory. On failure, the private recovery files remain for investigation. It never starts the application against recovered data or changes the live database. Run during an agreed window with enough RAM/disk, preferably after the 8 GB upgrade. No off-server restore success is claimed before a real snapshot drill passes.

A genuine production restore is an incident action: stop writes, preserve the failed database/evidence, identify the recovery point, verify the isolated recovery and audit any gap before switching volumes. Never automatically restore an older financial database as a deployment rollback. Previous image digests alone do not prove schema compatibility; an application-only rollback needs a reviewed compatibility decision.

### Diagnosing an incomplete first staging deployment

Plain `docker compose logs` needs the dynamic `SHG_ROOT`, `BACKEND_IMAGE` and `WEB_IMAGE` values; the controller supplies these from its saved manifest. A missing-variable error from a manual Compose command is not evidence that PostgreSQL itself failed.

The updated controller records stdout/stderr privately in `shared/last-command-failure.json` and exposes only safe phase names through CI/status. Operator-only commands, run from a password-authenticated administration session:

```bash
cd /home/agent/SHG
python3 control.py retry-initial
python3 control.py diagnostics
```

`retry-initial` uses only the recorded, digest-validated release attempt. It is restricted to staging without an active release and refuses to proceed if user, loan, draft or posting records exist. It retries migrations/startup in place; it never deletes, resets or restores the database. Diagnostics redact known database/backup passwords before showing the last failure. Neither command is permitted through the restricted CI SSH key. Install the reviewed updated controller first; the original version did not retain the failed migration's output.

The first VPS attempt exposed a packaging issue: extracting the setup archive under umask 0077 left the two PostgreSQL scripts mode 0600, so the container's postgres user could not source initialization. PostgreSQL had already created its data directory, then restarted and skipped initialization; the SHG login roles were absent. `initialize` now explicitly makes only those mounted public scripts mode 0644, while secret directories remain 0700. Regression tests reproduce restrictive extracted permissions.

For that confirmed incomplete first attempt only (roles absent and no application records), the non-destructive operator repair is:

```bash
cd /home/agent/SHG
chmod 0644 postgres/init.sh postgres/grant-runtime.sh
docker exec --user postgres nammashg-prod-db-1 sh /docker-entrypoint-initdb.d/10-shg.sh
python3 control.py retry-initial
```

This completes the previously skipped initialization using existing mounted passwords; it does not reset passwords or rebuild the database. The original initialization script is a first-creation script, not a general role-rotation command. Do not rerun it against existing SHG roles. If the retry still fails, inspect `python3 control.py diagnostics` before another change.

## 8. Production gate

After the VPS upgrade (or private remote scanner), correct HTTPS, off-server repository setup, a successful isolated restore and accepted recovery policy, update `shared/config.json` deliberately:

```json
{
  "mode": "production",
  "scannerHost": "clamav",
  "tlsVerified": true,
  "backupPolicyConfirmed": true,
  "backupIntervalHours": 24
}
```

The controller checks these gates, the available RAM for local ClamAV, a real trusted TLS handshake and access to the encrypted backup repository. It starts the scanner only when configured. Confirm an actual receipt scan and end-user UAT after activation. A configured but unreachable scanner still fails closed at payment submission; it never grants financial approval.

## Validation and remaining work

- Local controller tests cover immutable manifests, foreign-image/command rejection, secret preservation, migration failure, non-destructive maintenance, successful state recording, failed-backup handling and staging/production gates.
- The disposable production-template test checks V20 migrations, private runtime health, secure cookie forwarding, host rejection, inaccessible management and maintenance/recovery. It never starts SHG on the VPS or seeds production financial records.
- Existing HTTPS/browser/PWA smoke is updated for V20 and chooses an unused test subnet, preserving the saved local application.
- Still required: actual hosted GitHub run, one-time sudo/TLS setup, private GHCR pull access, off-server destination/credentials, real encrypted backup/restore drill, independent operational alerts, real-device/client UAT and production capacity measurement. These are not silently marked complete.

Security references: [GitHub private environment availability](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments), [GHCR authentication](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry), [ClamAV memory guidance](https://docs.clamav.net/Introduction.html), [PostgreSQL 17 WAL/PITR](https://www.postgresql.org/docs/17/continuous-archiving.html).
