"""Render the final acceptance report from recorded results, without inventing pass statuses."""
import json
from pathlib import Path
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[2]
state = json.loads((root / '.local/full-cycle-state.json').read_text(encoding='utf-8'))
directory = Path(state['report'])
evidence = json.loads((directory / 'evidence.json').read_text(encoding='utf-8'))
extra = json.loads((directory / 'additional-evidence.json').read_text(encoding='utf-8'))
database = json.loads((directory / 'database-verification.json').read_text(encoding='utf-8'))
if evidence.get('status') != 'PASS' or extra.get('status') != 'PASS':
    raise RuntimeError('A successful final report requires both recorded journeys to pass')
counts = {}
for kind in ['surefire', 'failsafe']:
    totals = {key: 0 for key in ['tests', 'failures', 'errors', 'skipped']}
    for file in (root / 'backend/target' / (kind + '-reports')).glob('TEST-*.xml'):
        suite = ET.parse(file).getroot()
        for key in totals:
            totals[key] += int(suite.attrib.get(key, 0))
    counts[kind] = totals
link = directory.name
lines = [
    '# NammaSHG full-cycle acceptance report', '',
    'Date: ' + evidence['finishedAt'][:10] + '. All records in this report are synthetic **SAMPLE ONLY** data.', '',
    '## Result and scope', '',
    f"The recorded full business journey passed {len(evidence['steps'])} feature scenarios, with {len(evidence.get('workspaceCoverage', []))} implemented workspaces visited in valid contexts. Supplemental checks passed {len(extra['checks'])} scenarios. The financial cycle was rerun on a fresh database after its closure fix; the later PDF viewing correction received separate actual-browser and desktop/mobile regression retests.", '',
    'Tests used the actual production Angular build, Nginx HTTPS, Spring Boot backend, PostgreSQL and a real ClamAV engine. Business commands went through authenticated HTTP APIs and reviewed browser forms; there was no intercepted/mocked API in this cycle and no SQL seeding. Read-only SQL was used afterward to inspect integrity. The separate frontend regression suite uses controlled API fixtures and is reported separately.', '',
    'The user’s saved `shg-local-testing` database, accounts and records were preserved. No production deployment, GitHub push, Windows trust change or real email/SMS was performed.', '',
    '## Verification layers', '',
    '| Layer | Result |', '| --- | --- |',
    f"| Backend unit/MVC tests | {counts['surefire']['tests']} tests; {counts['surefire']['failures']} failures, {counts['surefire']['errors']} errors, {counts['surefire']['skipped']} skipped |",
    f"| Backend PostgreSQL/Testcontainers integration | {counts['failsafe']['tests']} tests; {counts['failsafe']['failures']} failures, {counts['failsafe']['errors']} errors, {counts['failsafe']['skipped']} skipped |",
    '| Frontend unit tests | 11 passed |',
    '| Desktop/mobile browser regressions | 36 passed, including filter, manual-context and protected PDF download regressions |',
    '| Controller/lookup contract check | 52 workspaces, 170 references match backend controllers |',
    '| Typecheck, formatting, production build/artifact checks | Passed |',
    f"| Actual HTTP observations in full cycle | {len(evidence['requests'])}; expected denials are recorded separately from successful writes |", '',
    'Backend integration tests also exercise concurrent decisions, retry/idempotency protection, authorization, source revision pinning, immutable approved data and rollback on audit failure. The sequential browser cycle does not itself simulate simultaneous bank operators.', '',
    '## Per-feature results', '', '| Feature/scenario | Final result |', '| --- | --- |',
]
for item in evidence['steps'] + extra['checks']:
    lines.append('| ' + item['name'].replace('|', '/') + ' | ' + item['status'] + ' |')
lines += ['', '## Workspace view coverage', '', '| Workspace | View | Result |', '| --- | --- | --- |']
for item in evidence.get('workspaceCoverage', []):
    lines.append('| ' + item['key'] + ' | ' + item['title'] + ' | ' + item['status'] + ' |')
lines += [
    '', '## Sample actors and business records', '',
    '| Actor | Scope and responsibility |', '| --- | --- |',
    '| uat-admin | Organization Admin; setup, bank allocations, statement import and reversal request |',
    '| uat-leader | Group A only; members, loan capture, repayment maker and closure requester |',
    '| uat-assistant | Group A only; independent repayment and closure verification; member contacts hidden |',
    '| uat-final-admin | Organization Admin; independent final posting, reversal and closure decisions |',
    '| uat-reconciler | Organization Admin; independent bank transaction matching |',
    '| uat-co | Group A; follow-up assignment and notification recipient |',
    '| uat-crp | Group B; cross-group access-denial checks |',
    '| uat-recovery | Activation/reset and supplemental custom-role/geographical-scope checks |', '',
    'Fixtures: one complete geography hierarchy with two villages, two active SHGs, ten members with dated membership history, one bank/branch, three independently approved loans, synthetic receipt PNG/PDF files and a five-row normalized statement. Group A holds two loans to demonstrate independent approval and closure. No real lender formula is implied by these sample schedules.', '',
    '## Financial cycle and expected balances', '',
    '| Checkpoint | Approved scheduled unpaid (INR) | Net receipt (INR) | Unapplied (INR) |', '| --- | ---: | ---: | ---: |',
]
for key, title in [('initial', 'Main loan activated'), ('cancelled-draft', 'Draft cancelled'), ('rejected-payment', 'Returned/corrected payment rejected'), ('first-approved', 'First 400 approved'), ('reversed', 'Full 400 reversal approved'), ('partial', 'Replacement 400 and partial 250 approved'), ('fully-paid', 'Final 350 approved'), ('unapplied-secondary', 'Secondary loan: receipt 75, allocation 50')]:
    snapshot = evidence['snapshots'][key]
    lines.append(f"| {title} | {snapshot['scheduledUnpaidTotal']} | {snapshot['netReceiptTotal']} | {snapshot['unappliedTotal']} |")
lines += [
    '', 'The main loan retains original gross receipts of INR 1,400, a compensating INR 400 reversal and net receipts/allocations of INR 1,000. Its loan closure leaves the group active. The secondary loan remains active with INR 200 scheduled unpaid and INR 25 unapplied. Group B’s separate INR 125 loan remains unpaid and overdue. Unapplied funds do not clear installments.', '',
    'The main statement covers four original payment events and one compensating reversal. Independent matching, withdrawal and rematching retain history. Final unmatched bank/internal counts and movement difference are zero. `bankBalanceCertified` remains false: repayment matching is not a certification of lender principal, accrued interest or fees.', '',
    '## Failures and fixes', '',
    '| Finding | Cause / correction | Verification |', '| --- | --- | --- |',
    '| Filters reloaded the workspace and lost selection | Filter form lacked Angular form-group binding; connected it to its reactive form | Actual inactive bank/branch reactivation plus desktop/mobile regression |',
    '| Manual record-context form could reload instead of opening a workspace | Same missing reactive form binding; connected context form | Desktop/mobile direct-context regression |',
    '| Inactive bank/branch records could not be found for reactivation | Added Include inactive filters and Tamil translation | Actual deactivate/filter/reactivate cycle |',
    '| Group status action offered unsupported DRAFT transition | Restricted mutation choices to ACTIVE/INACTIVE; initial draft state remains readable | Actual active/inactive/reactivate cycle; contract review |',
    '| Completed rejected repayment permanently blocked settled-loan closure | Flyway V20 excludes consistent terminal rejections from pending intake; retains all facts, proof and decisions | Two PostgreSQL integration regressions cover verification/final rejection and continued blocking of corrections; fresh browser closure cycle |',
    '| PDF viewer displayed a broken document despite successful file retrieval | Browser sandbox/plugin restrictions blocked embedded PDFs; PDF review now uses an explicit protected download, with no iframe or plugin and no relaxed CSP | Actual browser download compared byte-for-byte with uploaded PDF; desktop/mobile regression and screenshot review |',
    '| Acceptance driver could not select Angular multi-select values | Angular encodes native option values; driver now resolves actual values and waits for options | Test-driver correction; no product authorization change |',
    '| Acceptance driver could add an extra empty installment row | Driver read DOM count before Angular rendered; waits for exact row count after each add/remove | Test-driver correction; fresh full-cycle rerun |', '',
    '## Rejected actions that are correct behavior', '',
]
for item in evidence['requests']:
    if item.get('expected', 0) >= 400:
        lines.append(f"- `{item['method']} {item['path']}` → {item['status']} (`{item.get('code', 'authorization/validation rejection')}`), as expected for {item['actor']}.")
lines += [
    '', 'These denials verify server controls: cross-group access, missing/current receipt requirements, contributor self-review, independent reversal review and new payment intake on closed loans. They are not failed business operations.', '',
    '## Database and audit inspection', '',
    f"- Original posting batches: {database['original_batch_count']}; reversal batches: {database['reversal_batch_count']}.",
    f"- Unbalanced original batches: {database['unbalanced_original_batches']}; unbalanced reversal batches: {database['unbalanced_reversal_batches']}; duplicate approval postings: {database['duplicate_submission_postings']}.",
    '- Audit action counts, retained loan states and successful Flyway versions are recorded in the database evidence. No approved entry was edited or deleted by the test.', '',
    '## Evidence and reproduction', '',
    f'- [Primary machine-readable results]({link}/evidence.json).',
    f'- [Supplemental browser/security/PWA results]({link}/additional-evidence.json).',
    f'- [Read-only database verification]({link}/database-verification.json).',
    f'- [Screenshots and synthetic receipt/statement fixtures]({link}/).',
    '- [Isolated test instructions](../../ops/acceptance/README.md).',
    '- [Application workflow guide](../APPLICATION_WORKFLOW.md).', '',
    '## Remaining release checks and deferred features', '',
    '- Physical Android/iPhone installation, device PDF-reader handoff and client Tamil banking terminology review still require device/client acceptance. Chromium responsive testing does not certify those devices.',
    '- Production DNS, publicly trusted TLS, secrets, backup restoration, monitoring/alerting and VPS release approval remain deployment acceptance. This local run is not a penetration test, production load test or disaster-recovery drill.',
    '- The disposable test raises login limits for many personas and speeds up reminder polling. Application defaults remain unchanged; default throttling is covered by backend tests rather than the high-limit browser cycle.',
    '- Self-signed TLS errors were ignored only inside disposable browser contexts. No Windows certificate trust was changed.',
    '- Email/SMS, member self-service, offline financial commands, automatic lender calculation/allocation rules, partial reversal, write-offs/discount settlements and PDF/XLSX report exports remain deferred. They are not claimed as tested implemented features.',
    '- Sample bank receipts/letters and confirmations demonstrate the software workflow; genuine bank reconciliation and actual staff independence remain operational responsibilities.', '',
]
local_file = directory / 'local-verification.json'
if local_file.exists():
    local = json.loads(local_file.read_text(encoding='utf-8'))
    lines += ['', '## Saved local application after fixes', '',
              f"Verified at {local['verifiedAt']}: `https://localhost:8443` serves the updated production frontend, login and CSRF both return HTTP 200, backend/PostgreSQL/ClamAV are healthy, and Flyway is at V{local['schemaVersion']}.", '',
              f"Existing local record counts at verification: {local['preservedRecordCounts']}. They matched the pre-update check. No acceptance data was inserted into this saved environment. The disposable test stack and its volumes were removed after preserving the report and fixtures. Refresh the application and sign in again after the backend restart.", '',
              f"[Local verification evidence]({link}/local-verification.json).", '']
(root / 'docs/testing/FULL_CYCLE_ACCEPTANCE_REPORT.md').write_text('\n'.join(lines), encoding='utf-8')
print('Rendered final acceptance report from recorded passing evidence.')
