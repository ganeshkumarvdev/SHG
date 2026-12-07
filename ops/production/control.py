#!/usr/bin/env python3
"""NammaSHG release/backup controller. Compatible with AlmaLinux's Python 3.6.

Install this file and the reviewed Compose/PostgreSQL configuration once. CI sends
only image digests, never arbitrary shell commands, Compose files or application data.
"""
import argparse
import contextlib
import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import socket
import ssl
import subprocess
import sys
import time
import urllib.request

ROOT = Path(__file__).resolve().parent
SHARED = ROOT / 'shared'
COMPOSE = ROOT / 'compose.yml'
PROJECT = 'nammashg-prod'
IMAGE_PREFIX = 'ghcr.io/gk1106/shg-'


def execute(args, output=None, environment=None):
    result = subprocess.run(args, stdout=output or subprocess.PIPE, stderr=subprocess.PIPE,
                            env=environment, universal_newlines=output is None, timeout=900)
    if result.returncode:
        # Docker/backup stderr may include interpolated configuration. Keep it private.
        message = result.stderr.decode('utf-8', errors='replace') if isinstance(result.stderr, bytes) else result.stderr
        atomic_json(SHARED / 'last-command-failure.json', {'program': args[0], 'exitCode': result.returncode,
                    'stderr': message, 'stdout': result.stdout if output is None else None, 'arguments': args})
        raise RuntimeError('Command failed (exit {}): {}'.format(result.returncode, args[0]))
    return result.stdout.strip() if output is None else None


def read_config():
    config = json.loads((SHARED / 'config.json').read_text(encoding='utf-8'))
    if config.get('mode') not in ('staging', 'production'):
        raise ValueError('Set mode to staging or production')
    return config


def validate_release(value):
    if set(value) != {'commit', 'backend', 'web'}:
        raise ValueError('Release must contain only commit, backend and web')
    if not re.fullmatch(r'[0-9a-f]{40}', value['commit']):
        raise ValueError('Invalid commit SHA')
    for kind in ('backend', 'web'):
        if not re.fullmatch(re.escape(IMAGE_PREFIX + kind) + r'@sha256:[0-9a-f]{64}', value[kind]):
            raise ValueError('Only digest-pinned NammaSHG GHCR images are allowed')
    return value


def compose(release, *args, **kwargs):
    config = read_config()
    environment = dict(os.environ, SHG_ROOT=str(ROOT), BACKEND_IMAGE=release['backend'],
                       WEB_IMAGE=release['web'], SCANNER_HOST=config.get('scannerHost', ''))
    return execute(['docker', 'compose', '-p', PROJECT, '-f', str(COMPOSE)] + list(args),
                   environment=environment, **kwargs)


@contextlib.contextmanager
def lock():
    import fcntl
    with (SHARED / 'operation.lock').open('a') as handle:
        fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
        yield


def atomic_json(path, value):
    temporary = path.with_suffix('.tmp')
    temporary.write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8')
    os.chmod(str(temporary), 0o600)
    temporary.replace(path)


def progress(name):
    atomic_json(SHARED / 'progress.json', {'step': name,
                'at': datetime.datetime.now(datetime.timezone.utc).isoformat()})
    print('NammaSHG step: ' + name, flush=True)


def current():
    path = SHARED / 'current.json'
    return validate_release(json.loads(path.read_text(encoding='utf-8'))) if path.exists() else None


def assert_production_ready(config):
    if config['mode'] == 'staging':
        return
    if not config.get('tlsVerified') or not config.get('backupPolicyConfirmed'):
        raise RuntimeError('Production requires verified TLS and an explicitly accepted backup policy')
    scanner = config.get('scannerHost', '')
    if not scanner:
        raise RuntimeError('Production requires a private receipt scanner')
    memory = int(Path('/proc/meminfo').read_text().split('MemTotal:')[1].split()[0])
    if scanner == 'clamav' and memory < 7 * 1024 * 1024:
        raise RuntimeError('Local ClamAV production mode requires the planned 8 GB VPS upgrade')
    if not shutil.which('restic') or not (SHARED / 'backup-environment.json').is_file():
        raise RuntimeError('Encrypted off-server backup configuration is required')
    if int(config.get('backupIntervalHours', 0)) < 1:
        raise RuntimeError('Set and confirm the backup interval/data-loss window')
    drill_file = SHARED / 'last-restore-check.json'
    if not drill_file.exists() or json.loads(drill_file.read_text(encoding='utf-8')).get('result') != 'PASS':
        raise RuntimeError('Run a successful isolated restore drill before enabling production')
    environment = backup_environment()
    execute(['restic', 'cat', 'config'], environment=environment)
    with socket.create_connection(('shg.gkbuilds.in', 443), timeout=10) as connection:
        with ssl.create_default_context().wrap_socket(connection, server_hostname='shg.gkbuilds.in'):
            pass


def backup_environment():
    values = json.loads((SHARED / 'backup-environment.json').read_text(encoding='utf-8'))
    allowed = {'RESTIC_REPOSITORY', 'RESTIC_PASSWORD_FILE', 'AWS_ACCESS_KEY_ID',
               'AWS_SECRET_ACCESS_KEY', 'AWS_DEFAULT_REGION', 'RESTIC_CACHE_DIR'}
    if set(values) - allowed or not values.get('RESTIC_REPOSITORY', '').startswith(('s3:', 'sftp:')):
        raise ValueError('Use a reviewed off-server Restic repository and allowed environment keys')
    if values.get('RESTIC_PASSWORD_FILE') != str(SHARED / 'secrets/restic_password'):
        raise ValueError('Use the dedicated recoverable Restic encryption password file')
    return dict(os.environ, **values)


def backup(release, require_offsite=False):
    """Quiesce web API writes, drain in-flight requests, export DB and private files.

    The backend stays running, preserving sessions. This deliberately creates a
    short maintenance window; it is a logical backup, NOT WAL/PITR recovery.
    """
    marker = SHARED / 'control' / 'maintenance'
    owned = not marker.exists()
    marker.touch(mode=0o644, exist_ok=True)
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    destination = SHARED / 'backup-work' / stamp
    destination.mkdir(parents=True, mode=0o700)
    try:
        time.sleep(65)  # Existing outer/inner Nginx requests time out at 60 s.
        with (destination / 'database.dump').open('wb') as handle:
            compose(release, 'exec', '-T', 'db', 'pg_dump', '-U', 'postgres', '-d', 'shg',
                    '-Fc', '--no-owner', '--no-acl', output=handle)
        with (destination / 'evidence.tar').open('wb') as handle:
            execute(['docker', 'run', '--rm', '--network', 'none', '--read-only', '--cap-drop', 'ALL',
                     '--security-opt', 'no-new-privileges:true', '--user', '10001:10001',
                     '--memory', '64m', '--cpus', '0.25', '--mount',
                     'type=bind,src=' + str(SHARED / 'evidence') + ',dst=/proof,readonly',
                     '--entrypoint', 'tar', release['backend'], '-C', '/proof', '-cf', '-', '.'], output=handle)
        atomic_json(destination / 'release.json', release)
        hashes = {}
        for name in ('database.dump', 'evidence.tar'):
            digest = hashlib.sha256()
            with (destination / name).open('rb') as handle:
                for block in iter(lambda: handle.read(1024 * 1024), b''):
                    digest.update(block)
            hashes[name] = digest.hexdigest()
        atomic_json(destination / 'sha256.json', hashes)
        secret_names = ('postgres_password', 'migrator_password', 'runtime_password', 'bootstrap_password')
        for name in secret_names:
            shutil.copyfile(str(SHARED / 'secrets' / name), str(destination / name))
            os.chmod(str(destination / name), 0o600)
        settings = SHARED / 'backup-environment.json'
        if settings.exists():
            environment = backup_environment()
            execute(['restic', 'backup', '--host', 'shg.gkbuilds.in', '--tag', PROJECT,
                     str(destination)], environment=environment)
            execute(['restic', 'check'], environment=environment)
            atomic_json(SHARED / 'last-backup.json', {'completedAt': stamp, 'offsite': True,
                                                       'release': release['commit']})
            # Exact task-owned plaintext directory only, after successful encrypted upload/check.
            if destination.parent != SHARED / 'backup-work' or destination.is_symlink():
                raise RuntimeError('Unsafe backup cleanup target')
            shutil.rmtree(str(destination))
        elif require_offsite:
            raise RuntimeError('Off-server backup unavailable; private local export retained')
        else:
            print('STAGING: private local backup retained; no off-server recovery is configured.')
    finally:
        if owned:
            marker.unlink()


def smoke():
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    for path in ('/healthz', '/api/v1/auth/csrf'):
        request = urllib.request.Request('http://127.0.0.1:18087' + path,
                                         headers={'Host': 'shg.gkbuilds.in', 'X-Real-IP': '127.0.0.1'})
        with opener.open(request, timeout=10) as response:
            if response.status != 200:
                raise RuntimeError('Release health check failed')


def assert_empty_initial_database(release):
    if read_config()['mode'] != 'staging' or current() is not None:
        raise RuntimeError('Initial retry is restricted to staging without an active release')
    for table in ('users', 'shg_loans', 'repayment_drafts', 'financial_ledger_batches'):
        present = compose(release, 'exec', '-T', 'db', 'psql', '-U', 'postgres', '-d', 'shg', '-X', '-At',
                          '-v', 'ON_ERROR_STOP=1', '-c', "SELECT to_regclass('public." + table + "')")
        if present:
            count = compose(release, 'exec', '-T', 'db', 'psql', '-U', 'postgres', '-d', 'shg', '-X', '-At',
                            '-v', 'ON_ERROR_STOP=1', '-c', 'SELECT count(*) FROM public.' + table)
            if count != '0':
                raise RuntimeError('Initial retry refused: existing application records require reviewed recovery')


def diagnostics():
    """Operator-only output; the forced CI key intentionally cannot invoke it."""
    path = SHARED / 'last-command-failure.json'
    if not path.exists():
        print('No retained command failure yet. Retry through the updated controller to capture it.')
        return
    failure = json.loads(path.read_text(encoding='utf-8'))
    text = '\n'.join([failure.get('stdout') or '', failure.get('stderr') or ''])
    for path in (SHARED / 'secrets').iterdir():
        if path.is_file():
            secret = path.read_text(encoding='utf-8').strip()
            if secret:
                text = text.replace(secret, '[redacted]')
    config = SHARED / 'backup-environment.json'
    if config.exists():
        for key, secret in json.loads(config.read_text(encoding='utf-8')).items():
            if key in ('AWS_ACCESS_KEY_ID', 'AWS_SECRET_ACCESS_KEY') and secret:
                text = text.replace(secret, '[redacted]')
    print('Failed program:', failure['program'], 'Exit:', failure['exitCode'])
    print('\n'.join(text.splitlines()[-80:])[-12000:])


def deploy(release, initial_retry=False):
    release = validate_release(release)
    config = read_config()
    assert_production_ready(config)
    if shutil.disk_usage(str(ROOT)).free < 5 * 1024 ** 3:
        raise RuntimeError('At least 5 GiB free disk is required')
    with lock():
        previous = current()
        # The postgres-owned 0700 directory cannot be traversed by agent; inspect
        # the directory itself, not PG_VERSION inside it.
        if initial_retry:
            progress('verify empty first-attempt staging database')
            assert_empty_initial_database(release)
        elif previous is None and (SHARED / 'database').is_dir():
            raise RuntimeError('Existing database without release metadata: use the guarded staging retry or reviewed recovery')
        if previous == release:
            smoke()
            print('Release already active; health verified.')
            return
        atomic_json(SHARED / 'attempt.json', release)
        progress('validate configuration')
        compose(release, 'config', '--quiet')
        progress('pull immutable images')
        compose(release, 'pull', 'db', 'migrate', 'grant-runtime', 'backend', 'web')
        if config.get('scannerHost') == 'clamav':
            compose(release, '--profile', 'scanning', 'pull', 'clamav')
        marker = SHARED / 'control' / 'maintenance'
        marker.touch(mode=0o644, exist_ok=True)
        try:
            if previous:
                progress('coordinated backup')
                backup(previous, require_offsite=config['mode'] == 'production')
            if previous:
                compose(previous, 'stop', '-t', '60', 'backend')
            progress('start PostgreSQL')
            compose(release, 'up', '-d', '--wait', 'db')
            progress('run Flyway migration')
            compose(release, 'run', '--rm', '--no-deps', 'migrate')
            progress('apply restricted runtime grants')
            compose(release, 'run', '--rm', '--no-deps', 'grant-runtime')
            if config.get('scannerHost') == 'clamav':
                compose(release, '--profile', 'scanning', 'up', '-d', '--wait', 'clamav')
            progress('start backend')
            compose(release, 'up', '-d', '--no-deps', '--wait', 'backend')
            progress('start web')
            compose(release, 'up', '-d', '--no-deps', '--wait', 'web')
            marker.unlink()
            smoke()
            if previous:
                atomic_json(SHARED / 'previous.json', previous)
            atomic_json(SHARED / 'current.json', release)
            progress('release healthy')
            print('Release {} active ({}).'.format(release['commit'], config['mode']))
        except Exception:
            marker.touch(mode=0o644, exist_ok=True)
            print('Deployment failed: maintenance retained. No database restore or blind schema rollback performed.', file=sys.stderr)
            raise


def initialize():
    if ROOT.is_symlink():
        raise RuntimeError('Deployment root must not be a symlink')
    # Extraction under a private umask may turn archive mode 0644 into 0600.
    # These public scripts are individual read-only bind mounts, read by the
    # postgres (999) / grant-job (10001) users, not the host agent user.
    for name in ('init.sh', 'grant-runtime.sh'):
        script = ROOT / 'postgres' / name
        if script.is_file():
            os.chmod(str(script), 0o644)
    for path in (SHARED, SHARED / 'secrets', SHARED / 'backup-work'):
        path.mkdir(parents=True, exist_ok=True, mode=0o700)
        os.chmod(str(path), 0o700)
    # Public marker directory contains no secrets; container UID 101 must traverse it.
    (SHARED / 'control').mkdir(exist_ok=True, mode=0o755)
    import secrets
    for name in ('postgres_password', 'migrator_password', 'runtime_password', 'bootstrap_password', 'restic_password'):
        path = SHARED / 'secrets' / name
        if not path.exists():
            with path.open('x', encoding='ascii') as handle:
                handle.write(secrets.token_hex(24))
            os.chmod(str(path), 0o444)  # Protected host parent; readable individual container bind mount.
    if not (SHARED / 'config.json').exists():
        atomic_json(SHARED / 'config.json', {'mode': 'staging', 'scannerHost': '', 'tlsVerified': False,
                    'backupPolicyConfirmed': False, 'backupIntervalHours': 24})
    print('Private configuration prepared. Existing secrets were retained. No containers started.')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('operation', choices=['initialize', 'deploy', 'retry-initial', 'diagnostics', 'backup', 'bootstrap', 'status', 'smoke'])
    parser.add_argument('--full-admin', action='store_true', help='Explicitly select all reviewed permissions for first Admin only')
    args = parser.parse_args()
    if args.operation == 'initialize':
        initialize()
    elif args.operation == 'deploy':
        payload = sys.stdin.buffer.read(2049)
        if len(payload) > 2048:
            raise ValueError('Release manifest too large')
        deploy(json.loads(payload.decode('utf-8')))
    elif args.operation == 'retry-initial':
        path = SHARED / 'attempt.json'
        if not path.is_file():
            raise RuntimeError('No recorded initial deployment attempt to retry')
        deploy(json.loads(path.read_text(encoding='utf-8')), initial_retry=True)
    elif args.operation == 'diagnostics':
        diagnostics()
    elif args.operation == 'backup':
        with lock():
            release = current()
            if not release:
                raise RuntimeError('No active release to back up')
            backup(release, require_offsite=read_config()['mode'] == 'production')
    elif args.operation == 'bootstrap':
        with lock():
            release = current()
            if not release:
                raise RuntimeError('Deploy an initial release first')
            arguments = ['run', '--rm', '--no-deps', 'bootstrap', '--spring.main.web-application-type=none', '--shg.bootstrap.enabled=true']
            if args.full_admin:
                permissions = (ROOT / 'permissions.txt').read_text(encoding='ascii').strip()
                if not re.fullmatch('[A-Z_]+(,[A-Z_]+)*', permissions):
                    raise ValueError('Invalid reviewed permission catalog')
                arguments.append('--shg.bootstrap.additional-permissions=' + permissions)
            compose(release, *arguments)
            print('Initial Admin created with forced password change. Read the temporary password privately on the server; do not paste it into chat or CI logs.')
    elif args.operation == 'smoke':
        smoke()
        print('Read-only application smoke passed.')
    else:
        metadata = SHARED / 'progress.json'
        print(json.dumps({'release': current(), 'mode': read_config()['mode'],
                          'maintenance': (SHARED / 'control' / 'maintenance').exists(),
                          'progress': json.loads(metadata.read_text(encoding='utf-8')) if metadata.exists() else None}))


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        print('NammaSHG operation failed: {}'.format(error), file=sys.stderr)
        sys.exit(1)
