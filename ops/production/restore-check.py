#!/usr/bin/env python3
"""Restore a selected encrypted snapshot into an isolated no-network test database.

Never restores into the live PostgreSQL service, never publishes a port, never
starts an application against recovered data. Run before enabling production and
regularly thereafter; this is a recovery drill, not an automatic rollback.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import tarfile
import time
import control

POSTGRES = 'postgres:17@sha256:b60e90042aa6b8dbecd58e224b3e36114dbf8ad754465264c2476ad58a86e45c'


def digest(path):
    value = hashlib.sha256()
    with path.open('rb') as handle:
        for block in iter(lambda: handle.read(1024 * 1024), b''):
            value.update(block)
    return value.hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('snapshot', help='Explicit Restic snapshot ID; latest is deliberately not accepted')
    args = parser.parse_args()
    if not re.fullmatch('[0-9a-f]{8,64}', args.snapshot):
        raise ValueError('Specify an explicit snapshot ID')
    name = 'shg-restore-check-' + secrets.token_hex(6)
    directory = control.SHARED / 'restore-checks' / name
    directory.mkdir(parents=True, mode=0o700)
    success = False
    try:
        control.execute(['restic', 'restore', args.snapshot, '--target', str(directory)],
                        environment=control.backup_environment())
        manifests = list(directory.rglob('sha256.json'))
        if len(manifests) != 1:
            raise ValueError('Expected one coordinated snapshot manifest')
        source = manifests[0].parent
        hashes = json.loads(manifests[0].read_text(encoding='utf-8'))
        if set(hashes) != {'database.dump', 'evidence.tar'}:
            raise ValueError('Unexpected backup manifest')
        for file, expected in hashes.items():
            if digest(source / file) != expected:
                raise ValueError('Backup archive hash mismatch')
        control.validate_release(json.loads((source / 'release.json').read_text(encoding='utf-8')))
        evidence = directory / 'verified-evidence'
        evidence.mkdir(mode=0o700)
        with tarfile.open(str(source / 'evidence.tar')) as archive:
            for member in archive.getmembers():
                path = Path(member.name)
                if path.is_absolute() or '..' in path.parts or not (member.isfile() or member.isdir()):
                    raise ValueError('Unsafe archive member')
            archive.extractall(str(evidence))
        control.execute(['docker', 'volume', 'create', name])
        control.execute(['docker', 'run', '-d', '--name', name, '--network', 'none', '--memory', '512m',
                         '--cpus', '0.5', '--mount', 'type=volume,src=' + name + ',dst=/var/lib/postgresql/data',
                         '-e', 'POSTGRES_DB=shg', '-e', 'POSTGRES_HOST_AUTH_METHOD=trust', POSTGRES])
        for attempt in range(90):
            result = subprocess.run(['docker', 'exec', name, 'pg_isready', '-U', 'postgres', '-d', 'shg'],
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            if result.returncode == 0:
                break
            time.sleep(1)
        else:
            raise RuntimeError('Isolated restore database did not start')
        control.execute(['docker', 'exec', name, 'psql', '-U', 'postgres', '-d', 'shg', '-v', 'ON_ERROR_STOP=1',
                         '-c', 'CREATE ROLE shg_migrator; CREATE ROLE shg_app;'])
        with (source / 'database.dump').open('rb') as handle:
            result = subprocess.run(['docker', 'exec', '-i', name, 'pg_restore', '-U', 'postgres', '-d', 'shg',
                                     '--exit-on-error', '--no-owner', '--no-acl'], stdin=handle,
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=900)
        if result.returncode:
            raise RuntimeError('Isolated database restoration failed; private recovery workspace retained')
        def sql(query):
            return control.execute(['docker', 'exec', name, 'psql', '-U', 'postgres', '-d', 'shg',
                                    '-X', '-At', '-v', 'ON_ERROR_STOP=1', '-c', query])
        for table, key in (('financial_ledger_entries', 'batch_id'), ('financial_ledger_reversal_entries', 'reversal_id')):
            invalid = sql("SELECT count(*) FROM (SELECT " + key + " FROM " + table + " GROUP BY " + key +
                          " HAVING sum(CASE side WHEN 'DEBIT' THEN amount ELSE -amount END)<>0) x")
            if invalid != '0':
                raise ValueError('Restored financial batches are unbalanced')
        rows = sql('SELECT id::text,sha256 FROM repayment_evidence_files UNION ALL SELECT id::text,sha256 FROM payment_reversal_evidence UNION ALL SELECT id::text,sha256 FROM loan_closure_evidence')
        count = 0
        for line in rows.splitlines():
            file_id, expected = line.split('|')
            if not re.fullmatch('[0-9a-f-]{36}', file_id) or digest(evidence / (file_id + '.blob')) != expected:
                raise ValueError('Restored proof is missing or its hash differs')
            count += 1
        record = {'snapshot': args.snapshot, 'result': 'PASS', 'evidenceFilesChecked': count,
                  'schemaVersion': sql('SELECT max(version::int) FROM flyway_schema_history WHERE success'),
                  'auditRecords': int(sql('SELECT count(*) FROM audit_logs'))}
        control.atomic_json(control.SHARED / 'last-restore-check.json', record)
        print(json.dumps(record))
        success = True
    finally:
        # Only this random task-owned container/volume is removed.
        subprocess.run(['docker', 'rm', '-f', name], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        subprocess.run(['docker', 'volume', 'rm', name], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        if success and directory.parent == control.SHARED / 'restore-checks' and not directory.is_symlink():
            shutil.rmtree(str(directory))


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        raise SystemExit('Restore drill failed: ' + str(error))
