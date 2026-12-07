"""Isolated real-HTTPS/UI/ClamAV acceptance; never reads or changes local-testing data."""
import argparse
import datetime
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ops"))
from prepare_local import prepare

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--resume', action='store_true', help='Rerun the UI on the retained test stack (normally use fresh data).')
parser.add_argument('--cleanup', action='store_true')
args = parser.parse_args()
state_path = ROOT / '.local' / 'full-cycle-state.json'
if (args.resume or args.cleanup) and state_path.exists():
    state = json.loads(state_path.read_text(encoding='utf-8'))
else:
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    state = {'project': 'shg-uat-' + secrets.token_hex(4), 'directory': str(ROOT / '.local' / ('uat-' + stamp)), 'report': str(ROOT / 'docs' / 'testing' / ('full-cycle-' + stamp))}
    state_path.parent.mkdir(exist_ok=True)
    state_path.write_text(json.dumps(state, indent=2), encoding='utf-8')
directory = Path(state['directory'])
environment = dict(os.environ, SHG_LOCAL_DIR=directory.as_posix(), SHG_HTTPS_PORT='0', SHG_IMAGE_TAG='acceptance', SHG_BOOTSTRAP_LOGIN='uat-admin')
command = ['docker', 'compose', '-p', state['project'], '-f', str(ROOT / 'compose.yml'), '-f', str(ROOT / 'compose.frontend.yml'), '-f', str(ROOT / 'ops/acceptance/compose.yml'), '--profile', 'evidence']

def compose(*arguments, timeout=420):
    result = subprocess.run(command + list(arguments), cwd=ROOT, env=environment, text=True, capture_output=True, timeout=timeout)
    if result.returncode:
        raise RuntimeError('Acceptance Compose failed: ' + ' '.join(arguments[:2]) + '\n' + result.stderr[-1500:])
    return result.stdout.strip()

if args.cleanup:
    # Exact task-created project only; never invoke down on shg-local-testing.
    if not state['project'].startswith('shg-uat-'):
        raise RuntimeError('Unexpected acceptance project name')
    compose('down', '--volumes', '--remove-orphans')
    print('Removed isolated acceptance stack; user local-testing volumes were untouched.', flush=True)
    sys.exit(0)

if not args.resume:
    prepare(directory)
    Path(state['report']).mkdir(parents=True, exist_ok=True)
    compose('config', '--quiet')
    print('Building isolated acceptance image.', flush=True)
    compose('build', 'backend')
    print('Starting isolated PostgreSQL, backend, HTTPS and real ClamAV.', flush=True)
    compose('up', '-d', '--wait', 'nginx', 'clamav', timeout=600)
    permissions = (ROOT / 'backend/src/main/java/org/shg/authorization/domain/Permission.java').read_text(encoding='utf-8').split('public enum Permission {', 1)[1].split('}', 1)[0]
    permissions = ','.join(value.strip() for value in permissions.split(',') if value.strip())
    compose('run', '--rm', '--no-deps', 'bootstrap', '--spring.main.web-application-type=none', '--shg.bootstrap.enabled=true', '--shg.bootstrap.additional-permissions=' + permissions)
    port = compose('port', 'nginx', '8443').rsplit(':', 1)[1]
    state['url'] = 'https://localhost:' + port
    state_path.write_text(json.dumps(state, indent=2), encoding='utf-8')
    print('Isolated test services ready at ' + state['url'], flush=True)

result = subprocess.run(['node', 'tools/full-cycle.mjs'], cwd=ROOT / 'frontend', env=dict(environment, SHG_ACCEPTANCE_URL=state['url'], SHG_ACCEPTANCE_DIRECTORY=str(directory), SHG_ACCEPTANCE_REPORT=state['report']), timeout=1800)
if result.returncode:
    print('Acceptance failed; test stack retained for diagnosis. No user data was modified.', flush=True)
else:
    print('Acceptance browser cycle completed; evidence: ' + state['report'], flush=True)
sys.exit(result.returncode)
