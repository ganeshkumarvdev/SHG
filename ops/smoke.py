"""Exercise a disposable HTTPS Compose stack; never use an existing project/database."""
import hashlib
import ipaddress
import datetime
import http.cookiejar
import json
import os
from pathlib import Path
import secrets
import shutil
import ssl
import struct
import subprocess
import time
import urllib.error
import urllib.request
import zlib
from prepare_local import prepare

ROOT = Path(__file__).resolve().parents[1]


def main() -> None:
    identifier = "smoke-" + secrets.token_hex(5)
    project = "shg-" + identifier
    directory = ROOT / ".local" / identifier
    environment = dict(os.environ, SHG_LOCAL_DIR=directory.as_posix(), SHG_HTTPS_PORT="0",
                       SHG_IMAGE_TAG=identifier, SHG_BOOTSTRAP_LOGIN="smoke-admin", SHG_EVIDENCE_SCANNER_HOST="", SHG_REMINDERS_SCHEDULER_ENABLED="true", SHG_REMINDERS_WORKER_DELAY_MS="1000")
    # A saved local environment may already own the default trusted proxy subnet.
    # Select an unused test subnet; never stop another application's network.
    network_ids = subprocess.run(['docker', 'network', 'ls', '-q'], check=True, text=True, capture_output=True).stdout.split()
    existing = json.loads(subprocess.run(['docker', 'network', 'inspect'] + network_ids,
                                         check=True, text=True, capture_output=True).stdout)
    occupied = [ipaddress.ip_network(c['Subnet']) for n in existing for c in (n.get('IPAM', {}).get('Config') or []) if c.get('Subnet')]
    for number in range(100, 200):
        candidate = ipaddress.ip_network(f'172.30.{number}.0/29')
        if not any(candidate.overlaps(n) for n in occupied if n.version == 4):
            environment.update(SHG_PROXY_SUBNET=str(candidate), SHG_PROXY_POOL=f'172.30.{number}.4/30',
                               SHG_PROXY_ADDRESS=f'172.30.{number}.2', SHG_PROXY_TRUST_REGEX=rf'172\.30\.{number}\.2')
            break
    else:
        raise RuntimeError('No isolated proxy subnet is available for the disposable smoke test')
    command = ["docker", "compose", "--project-name", project, "-f", str(ROOT / "compose.yml")]

    if os.environ.get("SHG_FRONTEND_SMOKE", "").lower() == "true":
        command.extend(["-f", str(ROOT / "compose.frontend.yml")])

    def compose(*arguments, check=True):
        result = subprocess.run(command + list(arguments), cwd=ROOT, env=environment,
                                text=True, capture_output=True, timeout=420)
        if check and result.returncode:
            # Avoid dumping config or secret-bearing process output.
            raise RuntimeError("Compose command failed: " + " ".join(arguments[:2]) + "\n" + result.stderr[-1800:])
        return result

    def sql(statement):
        return compose("exec", "-T", "db", "psql", "-U", "postgres", "-d", "shg", "-At", "-c", statement).stdout.strip()

    try:
        prepare(directory)
        compose("config", "--quiet")
        compose("build", "backend")
        compose("up", "--no-build", "-d", "nginx")
        bound = compose("port", "nginx", "8443").stdout.strip()
        port = int(bound.rsplit(":", 1)[1])
        if port == 0:
            raise RuntimeError("Docker did not allocate a published HTTPS port: " + bound)
        context = ssl.create_default_context(cafile=str(directory / "tls.crt"))
        jar = http.cookiejar.CookieJar()
        browser = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=context), urllib.request.HTTPCookieProcessor(jar))
        base = f"https://localhost:{port}"

        def request(path, method="GET", payload=None, headers=None, expected=200, raw=None):
            data = raw if raw is not None else (None if payload is None else json.dumps(payload).encode())
            request_headers = {"Content-Type": "application/json", **(headers or {})}
            request = urllib.request.Request(base + path, data=data, headers=request_headers, method=method)
            try:
                response = browser.open(request, timeout=15)
            except urllib.error.HTTPError as error:
                response = error
            with response:
                body = response.read()
                if response.status != expected:
                    raise AssertionError(f"{method} {path}: expected {expected}, received {response.status}")
                return json.loads(body) if body and response.headers.get_content_type() in ("application/json", "application/problem+json") else body, response.headers

        deadline = time.monotonic() + 30
        while True:
            try:
                csrf, headers = request("/api/v1/auth/csrf")
                break
            except (OSError, AssertionError):
                if time.monotonic() >= deadline:
                    raise
                time.sleep(1)
        cookie = headers.get("Set-Cookie", "")
        for flag in ("__Host-SHGSESSION=", "Secure", "HttpOnly", "Path=/", "SameSite=Lax"):
            if flag.lower() not in cookie.lower():
                raise AssertionError("Secure session cookie contract is missing " + flag)
        initial_cookie = next(value.value for value in jar if value.name == "__Host-SHGSESSION")
        request("/api/v1/loans", expected=401)
        request("/api/v1/auth/csrf", headers={"Host": "attacker.invalid"}, expected=421)
        request("/actuator/health", expected=404)
        request("/v3/api-docs", expected=404)
        request("/api/v1/auth/login", "POST", {"login": "smoke-admin", "password": "invalid"}, expected=403)
        if sql("SELECT count(*) FROM users") != "0":
            raise AssertionError("Normal migration/startup unexpectedly created a login account")
        compose("run", "--rm", "--no-deps", "bootstrap", "--spring.main.web-application-type=none", "--shg.bootstrap.enabled=true",
                "--shg.bootstrap.additional-permissions=GEOGRAPHY_MANAGE,GROUP_CREATE,BANK_MANAGE,LOAN_CREATE,LOAN_VIEW,LOAN_APPROVE,LOAN_SCHEDULE_MANAGE,REPAYMENT_RECORD,REPAYMENT_VIEW,RECONCILIATION_MANAGE,RECONCILIATION_VIEW,FOLLOWUP_RECORD,REMINDER_SEND,GROUP_VIEW,REPORT_VIEW,REPORT_EXPORT,LOAN_CLOSURE_VIEW,LOAN_CLOSURE_REQUEST,PASSWORD_RESET_ISSUE")
        password = (directory / "bootstrap_password").read_text(encoding="ascii")
        request("/api/v1/auth/login", "POST", {"login": "smoke-admin", "password": password},
                {"X-CSRF-TOKEN": csrf["token"], "Forwarded": "for=203.0.113.1;proto=http",
                 "X-Forwarded-For": "203.0.113.1", "X-Forwarded-Proto": "http"})
        if initial_cookie == next(value.value for value in jar if value.name == "__Host-SHGSESSION"):
            raise AssertionError("Login did not rotate the session")
        _, headers = request("/api/v1/auth/me")
        if "Strict-Transport-Security" not in headers:
            raise AssertionError("The backend did not recognize HTTPS from its trusted proxy")
        request("/api/v1/users", expected=403)
        request("/api/v1/auth/password-changes", "POST", {"currentPassword": password, "newPassword": "Smoke-Changed-Password-2026"},
                {"X-CSRF-TOKEN": csrf["token"]}, expected=403)
        csrf, _ = request("/api/v1/auth/csrf")
        request("/api/v1/auth/password-changes", "POST", {"currentPassword": password, "newPassword": "Smoke-Changed-Password-2026"},
                {"X-CSRF-TOKEN": csrf["token"]}, expected=204)
        csrf, _ = request("/api/v1/auth/csrf")
        request("/api/v1/auth/login", "POST", {"login": "smoke-admin", "password": "Smoke-Changed-Password-2026"}, {"X-CSRF-TOKEN": csrf["token"]})
        request("/api/v1/users")
        request("/api/v1/loans")
        csrf, _ = request("/api/v1/auth/csrf")

        def create(path, payload):
            result, _ = request(path, "POST", payload,
                                {"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16)}, expected=201)
            return result

        # Exercise actual multipart parsing, a writable private volume and the
        # mandatory-proof quarantine gate through TLS, not only MockMvc.
        village = create("/api/v1/geographical-units", {"code": "SMOKE-V", "name": "Synthetic village", "type": "VILLAGE", "reason": "Smoke test"})
        group = create("/api/v1/groups", {"code": "SMOKE-G", "name": "Synthetic group", "villageId": village["id"], "reason": "Smoke test"})
        bank = create("/api/v1/banks", {"code": "SMOKE-B", "name": "Synthetic bank", "reason": "Smoke test"})
        branch = create("/api/v1/banks/" + bank["id"] + "/branches", {"code": "SMOKE-BR", "name": "Synthetic branch", "reason": "Smoke test"})
        today = datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=5, minutes=30))).date().isoformat()
        loan = create("/api/v1/groups/" + group["id"] + "/loans", {"branchId": branch["id"], "registrationReference": "SMOKE-LOAN", "reason": "Smoke test", "allocationMode": "MANUAL",
                      "terms": {"effectiveFrom": today, "sanctionedAmount": "1000.00", "disbursedAmount": "0.00", "sanctionDate": today,
                                "tenure": "Source bank term", "frequency": "Source bank frequency", "sourceReference": "Synthetic letter"}})
        loan_path = "/api/v1/loans/" + loan["loanId"]
        settings, _ = request(loan_path + "/allocation-settings")
        if settings["totalElements"] != 1 or settings["items"][0]["mode"] != "MANUAL":
            raise AssertionError("Admin allocation setting was not retained at registration")
        schedule = create(loan_path + "/schedule-versions", {"termsVersionId": loan["versionId"], "effectiveFrom": today,
                          "sourceReference": "Synthetic bank schedule", "expectedVersion": loan["loanVersion"],
                          "installments": [{"installmentNumber": 1, "dueDate": today, "total": "1000.00"}], "reason": "Smoke test"})
        activated = create(loan_path + "/approvals", {"termsVersionId": loan["versionId"], "scheduleVersionId": schedule["versionId"],
                           "allocationSettingId": settings["items"][0]["id"], "expectedVersion": schedule["loanVersion"], "reason": "Synthetic Admin loan approval"})
        if activated["status"] != "ACTIVE":
            raise AssertionError("Admin loan approval did not activate the selected snapshots")
        retained, _ = request(loan_path + "/approval")
        if retained["id"] != activated["approvalId"]:
            raise AssertionError("Loan approval audit source was not retained")
        finance, _ = request(loan_path + "/financial-summary")
        if sql("SELECT has_table_privilege('shg_app','public.effective_repayment_allocations','SELECT') AND NOT has_table_privilege('shg_app','public.effective_repayment_allocations','INSERT') AND NOT has_table_privilege('shg_app','public.effective_repayment_allocations','UPDATE') AND NOT has_table_privilege('shg_app','public.effective_repayment_allocations','DELETE')") != "t":
            raise AssertionError("Runtime net-allocation projection must be SELECT-only")
        if finance["scheduledUnpaidTotal"] != "1000.00" or finance["appliedTotal"] != "0.00" or finance["bankReconciled"]:
            raise AssertionError("Unpaid schedule projection invented a posted or reconciled payment")
        if finance["reversedReceiptTotal"] != "0.00" or finance["netReceiptTotal"] != "0.00":
            raise AssertionError("Net receipt projection invented a posted reversal")
        due, _ = request(loan_path + "/financial-installments")
        if due["items"][0]["state"] != "DUE" or due["items"][0]["unpaidAmount"] != "1000.00":
            raise AssertionError("Scheduled installment did not remain due before final payment approval")
        denied, _ = request("/api/v1/repayment-submissions/00000000-0000-0000-0000-000000000000/approval-decisions", "POST",
                            {"verdict": "APPROVED", "expectedDraftVersion": 3, "expectedPlanRevision": 0,
                             "bankAllocationConfirmed": False, "advanceApproved": False, "reason": "Synthetic missing authority check"},
                            {"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16)}, expected=403)
        if denied.get("code") != "ACCESS_DENIED":
            raise AssertionError("Final approval did not enforce organization-level payment approval authority")
        reverse_denied, _ = request("/api/v1/repayment-submissions/00000000-0000-0000-0000-000000000000/reversal-requests", "POST",
                                    {"originalBatchId": "00000000-0000-0000-0000-000000000000", "expectedRequestRevision": 0,
                                     "bankEvidenceReference": "Synthetic missing authority", "reason": "Reversal requires explicit Admin authority"},
                                    {"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16)}, expected=403)
        if reverse_denied.get("code") != "ACCESS_DENIED":
            raise AssertionError("Reversal request did not enforce explicit organization authority")
        followup = create(loan_path + "/followups", {"expectedRevision": 0,
                          "assignedUserId": sql("SELECT id FROM users WHERE active AND NOT must_change_password LIMIT 1"),
                          "followupDate": today, "method": "Telephone", "outcome": "No payment reported",
                          "remarks": "Synthetic contact observation", "noPaymentReported": True, "reason": "Smoke follow-up"})
        contacts, _ = request(loan_path + "/followups/" + followup["id"] + "/revisions")
        unchanged, _ = request(loan_path + "/financial-summary")
        if contacts["totalElements"] != 1 or unchanged != finance:
            raise AssertionError("Follow-up history missing or contact changed financial summary")
        policy = create(loan_path + "/reminder-policies", {"expectedRevision": 0, "enabled": True,
                         "intervalHours": 24, "upcomingDays": 0, "reason": "Synthetic reminder policy"})
        recipient = sql("SELECT id FROM users WHERE active AND NOT must_change_password LIMIT 1")
        enrolment = create(loan_path + "/reminder-schedules/" + recipient + "/INSTALLMENTS",
                           {"expectedRevision": 0, "enabled": True, "policyRevision": policy["revision"],
                            "pollMinutes": 60, "reason": "Synthetic explicit automatic delivery enrolment"})
        delivery_deadline = time.monotonic() + 30
        while True:
            attempts, _ = request(loan_path + "/reminder-schedule-attempts")
            if attempts["items"]:
                if attempts["items"][0]["status"] != "DELIVERED":
                    raise AssertionError("Enrolled scheduler did not deliver the due reminder")
                break
            if time.monotonic() >= delivery_deadline:
                raise AssertionError("Enabled worker did not process its explicit enrolment")
            time.sleep(0.5)
        inbox, _ = request("/api/v1/notifications?unreadOnly=true")
        if inbox["totalElements"] != 1 or inbox["items"][0]["kind"] != "DUE":
            raise AssertionError("Scheduled in-app installment reminder was not delivered")
        repeat = create(loan_path + "/reminder-runs", {"expectedPolicyRevision": policy["revision"],
                        "recipientId": recipient, "reason": "Synthetic cooldown check"})
        if repeat["deliveredCount"] != 0:
            raise AssertionError("Reminder repeat interval was ignored")
        request("/api/v1/notifications/" + inbox["items"][0]["id"] + "/read", "POST",
                headers={"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16)})
        dashboard, _ = request("/api/v1/dashboard/notification-summary")
        unchanged, _ = request(loan_path + "/financial-summary")
        if dashboard["unreadNotifications"] != 0 or unchanged != finance:
            raise AssertionError("Notification acknowledgement or non-posting boundary failed")
        portfolio, _ = request("/api/v1/dashboard/operations")
        report, _ = request("/api/v1/reports/loans?size=1")
        if portfolio["loans"] != 1 or portfolio["approvedScheduledUnpaidTotal"] != "1000.00" or portfolio["bankBalanceCertified"]:
            raise AssertionError("Operational portfolio financial basis differs from approved schedule")
        if report["totalElements"] != 1 or report["items"][0]["loanId"] != loan["loanId"]:
            raise AssertionError("Scoped loan report did not return the synthetic loan")
        exported, export_headers = request("/api/v1/reports/loans/exports", "POST",
                                          {"filters": {}, "reason": "Synthetic scoped CSV export"}, {"X-CSRF-TOKEN": csrf["token"]})
        if loan["loanId"] not in exported.decode("utf-8-sig") or export_headers.get("X-Content-Type-Options") != "nosniff":
            raise AssertionError("Loan CSV export or download headers failed")
        if sql("SELECT count(*) FROM audit_logs WHERE action='REPORT_EXPORTED'") != "1":
            raise AssertionError("CSV export was not audited")
        for view in ("reporting_loan_facts", "reporting_installment_balances", "reporting_payment_facts"):
            if sql(f"SELECT has_table_privilege('shg_app','public.{view}','SELECT') AND NOT has_table_privilege('shg_app','public.{view}','INSERT,UPDATE,DELETE')") != "t":
                raise AssertionError("Reporting view privileges exceed read-only access")
        closure, _ = request(loan_path + "/closure-eligibility")
        if "SCHEDULE_UNPAID" not in closure["blockers"] or closure["loanStatus"] != "ACTIVE":
            raise AssertionError("Closure eligibility did not preserve unpaid schedule blocker")
        rejected, _ = request(loan_path + "/closure-requests", "POST",
                              {"expectedRequestRevision": 0, "expectedLoanVersion": closure["loanVersion"],
                               "bankClosureReference": "Synthetic zero-balance claim", "bankClosureDate": today,
                               "bankOutstandingAmount": "0.00", "reason": "Zero claim cannot bypass official dues"},
                              {"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16)}, expected=409)
        if rejected["code"] != "CLOSURE_INELIGIBLE":
            raise AssertionError("Closure request bypassed financial prerequisites")
        request(loan_path + "/closure-requests/00000000-0000-0000-0000-000000000000/approval-decisions", "POST",
                {"expectedRequestRevision": 1, "verdict": "APPROVED", "bankZeroBalanceConfirmed": True,
                 "allChargesSettled": True, "bankStatementReconciled": True, "reason": "Missing organization closure authority"},
                {"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16)}, expected=403)
        csv_header = "transaction_id,booking_date,value_date,kind,amount,currency,reference"
        template, _ = request(loan_path + "/bank-statement-template")
        if template.decode("utf-8").strip() != csv_header:
            raise AssertionError("Normalized loan-payment template changed unexpectedly")
        bank_csv = (csv_header + f"\r\nSMOKE-BANK-1,{today},{today},PAYMENT,0.30,INR,SYNTHETIC-BANK-REF\r\n").encode()
        csv_boundary = "shg-bank-" + secrets.token_hex(12)
        csv_fields = {"periodFrom": today, "periodTo": today, "expectedImportRevision": "0", "statementReference": "Synthetic bank source",
                      "bankIdentityConfirmed": "true", "reason": "Smoke normalized CSV import"}
        csv_form = b"".join((f"--{csv_boundary}\r\nContent-Disposition: form-data; name=\"{name}\"\r\n\r\n{value}\r\n").encode() for name, value in csv_fields.items())
        csv_form += (f"--{csv_boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"loan-payments.csv\"\r\nContent-Type: text/csv\r\n\r\n").encode() + bank_csv + f"\r\n--{csv_boundary}--\r\n".encode()
        imported, _ = request(loan_path + "/bank-statements", "POST", headers={"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16),
                             "Content-Type": "multipart/form-data; boundary=" + csv_boundary}, raw=csv_form, expected=201)
        if imported["rows"] != 1 or imported["newTransactions"] != 1:
            raise AssertionError("Bank import did not retain its single canonical transaction")
        bank_rows, _ = request(loan_path + "/bank-statements/" + imported["importId"] + "/rows")
        bank_transaction = bank_rows["items"][0]["transaction"]["id"]
        candidates, _ = request(loan_path + "/bank-transactions/" + bank_transaction + "/candidates")
        if candidates["totalElements"] != 0:
            raise AssertionError("Import created or matched an unposted financial event")
        reconciliation, _ = request(loan_path + f"/reconciliation-summary?from={today}&to={today}")
        if reconciliation["unmatchedBankTransactions"] != 1 or reconciliation["internalEvents"] != 0 or reconciliation["bankBalanceCertified"]:
            raise AssertionError("Bank import incorrectly certified a balance or changed the ledger")
        for view in ("active_bank_reconciliation_matches", "reconciliation_ledger_events"):
            if sql("SELECT has_table_privilege('shg_app','public." + view + "','SELECT') AND NOT has_table_privilege('shg_app','public." + view + "','INSERT') AND NOT has_table_privilege('shg_app','public." + view + "','UPDATE') AND NOT has_table_privilege('shg_app','public." + view + "','DELETE')") != "t":
                raise AssertionError("Reconciliation projections must be SELECT-only")
        draft = create(loan_path + "/repayment-drafts", {"facts": {"paymentDate": today, "amount": "0.30", "paymentMode": "SOURCE_MODE"}, "reason": "Synthetic intake"})

        def chunk(kind, data):
            return struct.pack("!I", len(data)) + kind + data + struct.pack("!I", zlib.crc32(kind + data) & 0xffffffff)

        png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack("!IIBBBBB", 2, 2, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(b"\0" * 14)) + chunk(b"IEND", b"")
        boundary = "shg-" + secrets.token_hex(12)
        form = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"expectedVersion\"\r\n\r\n{draft['version']}\r\n"
                f"--{boundary}\r\nContent-Disposition: form-data; name=\"reason\"\r\n\r\nSynthetic receipt\r\n"
                f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"receipt.png\"\r\nContent-Type: image/png\r\n\r\n").encode() + png + f"\r\n--{boundary}--\r\n".encode()
        uploaded, _ = request("/api/v1/repayment-drafts/" + draft["draftId"] + "/evidence", "POST",
                              headers={"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16), "Content-Type": "multipart/form-data; boundary=" + boundary},
                              expected=202, raw=form)
        mode = compose("exec", "-T", "backend", "stat", "-c", "%a", "/var/lib/shg/evidence/" + uploaded["evidenceId"] + ".blob").stdout.strip()
        if mode != "600":
            raise AssertionError("Private receipt blob is not owner-readable/writable only")
        evidence_path = "/api/v1/repayment-drafts/" + draft["draftId"] + "/evidence/" + uploaded["evidenceId"]
        request(evidence_path + "/content", expected=409)
        scan_error, _ = request(evidence_path + "/security-scan", "POST", {}, {"X-CSRF-TOKEN": csrf["token"]}, expected=503)
        if scan_error.get("code") != "EVIDENCE_SCAN_UNAVAILABLE":
            raise AssertionError("Receipt scanning failed before reaching the configured quarantine gate")
        requirement, _ = request("/api/v1/repayment-drafts/" + draft["draftId"] + "/evidence-requirement")
        if not requirement["required"] or requirement["uploadRequirementSatisfied"]:
            raise AssertionError("Unscanned proof satisfied the mandatory receipt requirement")
        blocked, _ = request("/api/v1/repayment-drafts/" + draft["draftId"] + "/submissions", "POST",
                             {"expectedVersion": draft["version"], "evidenceIds": [uploaded["evidenceId"]], "reason": "Unscanned receipt cannot be submitted"},
                             {"X-CSRF-TOKEN": csrf["token"], "Idempotency-Key": secrets.token_hex(16)}, expected=409)
        if blocked.get("code") != "PAYMENT_PROOF_REQUIRED":
            raise AssertionError("The submission endpoint did not enforce clean mandatory proof")
        # Spoofed XFF was overwritten: only the actual proxy-observed address bucket exists.
        spoof_hash = hashlib.sha256(b"address:203.0.113.1").hexdigest()
        if sql("SELECT count(*) FROM login_rate_buckets WHERE key_hash = '" + spoof_hash + "'") != "0":
            raise AssertionError("Nginx accepted a forged client address")
        if sql("SELECT count(*) FROM flyway_schema_history WHERE success AND version IS NOT NULL") != "20":
            raise AssertionError("Migration level differs from the reviewed V1-V20 chain")
        if sql("SELECT has_table_privilege('shg_app','public.flyway_schema_history','UPDATE')") != "f":
            raise AssertionError("Runtime can edit migration history")
        if sql("SELECT has_schema_privilege('shg_app','public','CREATE')") != "f":
            raise AssertionError("Runtime has schema DDL access")
        if sql("SELECT rolsuper OR rolcreatedb OR rolcreaterole FROM pg_roles WHERE rolname='shg_app'") != "f":
            raise AssertionError("Runtime role has administrative privileges")
        for service in ("db", "backend"):
            identity = compose("ps", "-q", service).stdout.strip()
            inspected = subprocess.run(["docker", "inspect", identity], capture_output=True, text=True, check=True)
            container = json.loads(inspected.stdout)[0]
            if container["HostConfig"].get("PortBindings"):
                raise AssertionError(service + " publishes a private port")
            if service == "backend":
                if container["Config"]["User"] != "10001:10001" or not container["HostConfig"]["ReadonlyRootfs"]:
                    raise AssertionError("Backend is not running non-root with a read-only filesystem")
                if any(value.startswith("SHG_DB_PASSWORD=") or value.startswith("SPRING_DATASOURCE_PASSWORD=")
                       for value in container["Config"].get("Env", [])):
                    raise AssertionError("Backend database password was supplied as environment text")
        recovering = create("/api/v1/users", {"login": "smoke-recovery", "temporaryPassword": "Smoke-Recovery-Temp-2026", "reason": "Synthetic recovery user"})
        grant, grant_headers = request("/api/v1/users/" + recovering["id"] + "/password-reset-grants", "POST",
                                       {"expectedVersion": recovering["version"], "currentPassword": "Smoke-Changed-Password-2026", "reason": "Synthetic verified operator handoff"},
                                       {"X-CSRF-TOKEN": csrf["token"]}, expected=201)
        stored_hash = sql("SELECT token_hash FROM password_reset_grants WHERE id='" + grant["grantId"] + "'")
        if stored_hash != hashlib.sha256(grant["token"].encode()).hexdigest() or "no-store" not in grant_headers.get("Cache-Control", ""):
            raise AssertionError("Recovery grant storage/cache boundary failed")
        admin_browser = browser
        browser = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=context), urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
        recovery_csrf, _ = request("/api/v1/auth/csrf")
        request("/api/v1/auth/password-resets", "POST", {"token": grant["token"], "newPassword": "Smoke-Recovered-Password-2026"}, {"X-CSRF-TOKEN": recovery_csrf["token"]}, expected=204)
        request("/api/v1/auth/me", expected=401)
        recovery_csrf, _ = request("/api/v1/auth/csrf")
        replay, _ = request("/api/v1/auth/password-resets", "POST", {"token": grant["token"], "newPassword": "Smoke-Recovered-Password-2026"}, {"X-CSRF-TOKEN": recovery_csrf["token"]}, expected=400)
        if replay["code"] != "INVALID_PASSWORD_RESET":
            raise AssertionError("Recovery secret could be replayed")
        request("/api/v1/auth/login", "POST", {"login": "smoke-recovery", "password": "Smoke-Recovered-Password-2026"}, {"X-CSRF-TOKEN": recovery_csrf["token"]})
        browser = admin_browser
        if sql("SELECT count(*) FROM audit_logs WHERE action='PASSWORD_RESET_COMPLETED'") != "1":
            raise AssertionError("Recovery credential rotation was not audited")
        if os.environ.get("SHG_FRONTEND_SMOKE", "").lower() == "true":
            result = subprocess.run(["node", "tools/runtime-smoke.mjs"], cwd=ROOT / "frontend",
                                    env=dict(os.environ, SHG_FRONTEND_URL=base), text=True, capture_output=True, timeout=180)
            if result.returncode:
                raise RuntimeError("Frontend browser acceptance failed:\n" + result.stdout[-2000:] + result.stderr[-3000:])
            print(result.stdout.strip())
        # Readiness must actually depend on PostgreSQL, not only an open HTTP socket.
        compose("stop", "db")
        probe = compose("exec", "-T", "backend", "java", "-cp", "/opt/shg/probe", "org.shg.bootstrap.ContainerHealthProbe", check=False)
        if probe.returncode == 0:
            raise AssertionError("Readiness stayed healthy after stopping PostgreSQL")
        print("HTTPS Compose smoke passed: V20 migrations, assisted recovery/hash-only single-use grant, bank-evidence closure eligibility/approval gates, scoped reports/CSV export, enrolled automatic delivery/payment-review infrastructure, in-app reminder delivery/cooldown/acknowledgement, scoped non-posting follow-ups, normalized bank CSV import/unmatched projections, Admin loan approval, restricted runtime, TLS/CSRF/sessions, private receipt quarantine and DB readiness.")
    except Exception:
        # Bootstrap and SQL output are deliberately excluded. Application startup
        # logs contain no configured credential values in this synthetic stack.
        print(compose("logs", "--no-color", "--tail", "35", "migrate", "backend", "nginx", check=False).stdout)
        raise
    finally:
        cleanup = compose("down", "--volumes", "--remove-orphans", check=False)
        if cleanup.returncode:
            print("Cleanup failed for isolated project " + project + "; run docker compose --project-name " + project + " down --volumes manually.")
        subprocess.run(["docker", "image", "rm", "shg-backend:" + identifier], capture_output=True, check=False)
        # Only remove the exact temporary directory this invocation created.
        if directory.resolve().parent == (ROOT / ".local").resolve() and directory.name == identifier and directory.exists():
            for item in directory.iterdir():
                if item.is_file():
                    os.chmod(item, 0o600)
            shutil.rmtree(directory)


if __name__ == "__main__":
    main()
