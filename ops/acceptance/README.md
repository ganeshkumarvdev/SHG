# Isolated full-cycle acceptance

These scripts exercise the real production Angular build, Nginx, backend, PostgreSQL and ClamAV with clearly synthetic records. They never use the saved `shg-local-testing` database or its accounts.

Prerequisites: Docker Desktop running, Java 17 backend image build prerequisites, Python, Node 24, installed frontend dependencies and Chrome on Windows. Network access is needed for uncached images and antivirus definitions. The scripts use a separate `172.30.99.0/29` proxy network and an ephemeral localhost HTTPS port.

From `frontend`, build the isolated UI:

```powershell
npm.cmd exec -- ng build --output-path ../.local/full-cycle-dist
```

From the repository root:

```powershell
python ops/acceptance/run.py
node frontend/tools/full-cycle-extra.mjs
python ops/acceptance/audit.py
python ops/acceptance/report.py
```

The first command creates a unique `shg-uat-*` Compose project, bootstraps an isolated Admin, then runs the browser journey. It retains the stack for diagnosis. The supplemental command uses that same stack after the primary journey passes. Do not rebuild its mounted frontend assets during a run. A fresh run requires cleaning up the previous stack first because its private test subnet is intentionally fixed.

Evidence is written to `docs/testing/full-cycle-<UTC timestamp>/`; private bootstrap files and stack state live under ignored `.local/`. Test credentials in the scripts are synthetic, restricted to this disposable environment and unsuitable for deployment. Screenshots and fixtures contain sample records only. No production credentials are read or reset.

The test override increases login rate limits to accommodate many synthetic actors and accelerates reminder polling. It does not change the application defaults. Default throttling, race conditions and rollback safeguards are exercised by the Maven integration suite. Self-signed TLS errors are ignored only in the disposable browser contexts; Windows trust settings are unchanged.

Cleanup the exact task-created environment:

```powershell
python ops/acceptance/run.py --cleanup
```

This removes only the `shg-uat-*` containers and volumes recorded in `.local/full-cycle-state.json`. It preserves the user's local-testing stack and the generated reports. `--resume` reuses the stack for diagnostics; the primary journey creates records and is not an idempotent replay, so use a fresh stack for a full rerun.
