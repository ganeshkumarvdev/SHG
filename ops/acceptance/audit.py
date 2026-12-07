"""Read-only verification of the isolated acceptance database; never seeds or edits data."""
import json
from pathlib import Path
import subprocess

root = Path(__file__).resolve().parents[2]
state = json.loads((root / '.local/full-cycle-state.json').read_text(encoding='utf-8'))
if not state['project'].startswith('shg-uat-'):
    raise RuntimeError('Only isolated acceptance projects are allowed')

checks = {
    'unbalanced_original_batches': "SELECT count(*) FROM (SELECT batch_id FROM financial_ledger_entries GROUP BY batch_id HAVING sum(CASE side WHEN 'DEBIT' THEN amount ELSE -amount END)<>0) x",
    'unbalanced_reversal_batches': "SELECT count(*) FROM (SELECT reversal_id FROM financial_ledger_reversal_entries GROUP BY reversal_id HAVING sum(CASE side WHEN 'DEBIT' THEN amount ELSE -amount END)<>0) x",
    'duplicate_submission_postings': "SELECT count(*) FROM (SELECT a.submission_id FROM financial_ledger_batches b JOIN payment_approvals a ON a.id=b.approval_id GROUP BY a.submission_id HAVING count(*)>1) x",
    'original_batch_count': 'SELECT count(*) FROM financial_ledger_batches',
    'reversal_batch_count': 'SELECT count(*) FROM financial_ledger_reversals',
    'audit_actions': 'SELECT coalesce(json_agg(t),\'[]\'::json) FROM (SELECT action,count(*) AS records FROM audit_logs GROUP BY action ORDER BY action) t',
    'loan_states': 'SELECT json_agg(t) FROM (SELECT registration_reference,status FROM shg_loans ORDER BY registration_reference) t',
    'flyway_versions': 'SELECT json_agg(version ORDER BY installed_rank) FROM flyway_schema_history WHERE success AND version IS NOT NULL',
}
results = {}
scanner = subprocess.run(['docker', 'exec', state['project'] + '-clamav-1', 'clamdscan', '--version'], check=True, capture_output=True, text=True)
results['real_scanner_version'] = scanner.stdout.strip()
for name, sql in checks.items():
    command = ['docker', 'exec', state['project'] + '-db-1', 'psql', '-U', 'postgres', '-d', 'shg', '-X', '-A', '-t', '-v', 'ON_ERROR_STOP=1', '-c', 'BEGIN READ ONLY; ' + sql + '; COMMIT;']
    completed = subprocess.run(command, check=True, capture_output=True, text=True)
    lines = [line for line in completed.stdout.splitlines() if line not in ('BEGIN', 'COMMIT')]
    results[name] = json.loads('\n'.join(lines))
for name in ['unbalanced_original_batches', 'unbalanced_reversal_batches', 'duplicate_submission_postings']:
    if results[name] != 0:
        raise AssertionError(name)
if results['original_batch_count'] != 5 or results['reversal_batch_count'] != 1:
    raise AssertionError('Unexpected number of sample postings/reversals')
(Path(state['report']) / 'database-verification.json').write_text(json.dumps(results, indent=2), encoding='utf-8')
print('Read-only audit/ledger checks passed; evidence saved without credentials or payment payloads.')
