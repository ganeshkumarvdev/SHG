"""Production-template integration check on a disposable local/CI stack only."""
import importlib.util
import json
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[2]


def main():
    identifier = secrets.token_hex(5)
    project = 'shg-release-smoke-' + identifier
    directory = ROOT / '.local' / project
    web = 'shg-web:release-check-' + identifier
    backend = os.environ.get('SHG_TEST_BACKEND_IMAGE', 'shg-backend:local-testing')
    environment = dict(os.environ, SHG_ROOT=directory.as_posix(), BACKEND_IMAGE=backend, WEB_IMAGE=web)
    command = ['docker', 'compose', '-p', project, '-f', str(directory / 'compose.yml'),
               '-f', str(directory / 'test.yml')]
    def run(args, check=True):
        result = subprocess.run(args, cwd=ROOT, env=environment, text=True, capture_output=True, timeout=420)
        if check and result.returncode:
            raise RuntimeError('Production-template check failed: ' + ' '.join(args[:3]) + '\n' + result.stderr[-1200:])
        return result.stdout.strip()
    try:
        directory.mkdir(parents=True, mode=0o700)
        for name in ('compose.yml', 'control.py'):
            shutil.copyfile(ROOT / 'ops/production' / name, directory / name)
        (directory / 'postgres').mkdir()
        for name in ('init.sh', 'grant-runtime.sh'):
            script = directory / 'postgres' / name
            script.write_bytes((ROOT / 'ops/postgres' / name).read_bytes().replace(b'\r\n', b'\n'))
            os.chmod(script, 0o600)  # Reproduce private-umask extraction on Linux.
        spec = importlib.util.spec_from_file_location('disposable_control', directory / 'control.py')
        controller = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(controller)
        controller.initialize()
        # Named test volumes preserve Linux ownership on Docker Desktop. This
        # override never applies to the real server or another Compose project.
        (directory / 'test.yml').write_text('''services:
  db:
    volumes: [test-db:/var/lib/postgresql/data]
  backend:
    volumes: [test-evidence:/var/lib/shg/evidence]
  web:
    ports: !override ['127.0.0.1::8080']
volumes:
  test-db:
  test-evidence:
''', encoding='utf-8')
        run(['docker', 'build', '-f', 'ops/production/Dockerfile.web', '-t', web, '.'])
        run(command + ['config', '--quiet'])
        run(command + ['up', '-d', '--wait', 'web'])
        port = run(command + ['port', 'web', '8080']).rsplit(':', 1)[1]
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        def request(path, status=200, host='shg.gkbuilds.in'):
            req = urllib.request.Request('http://127.0.0.1:' + port + path,
                                         headers={'Host': host, 'X-Real-IP': '192.0.2.10',
                                                  'X-Forwarded-Proto': 'http'})
            try:
                response = opener.open(req, timeout=10)
            except urllib.error.HTTPError as response:
                if response.code != status:
                    raise AssertionError(path + ': unexpected rejection ' + str(response.code))
                return response
            if response.status != status:
                raise AssertionError(path + ': unexpected response')
            return response
        for path in ('/healthz', '/login', '/ngsw.json', '/api/v1/auth/csrf'):
            response = request(path)
            if path == '/api/v1/auth/csrf':
                cookies = response.headers.get('Set-Cookie', '')
                assert '__Host-SHGSESSION=' in cookies and 'Secure' in cookies and 'HttpOnly' in cookies
        request('/api/v1/auth/csrf', 421, 'untrusted.invalid')
        request('/actuator/health', 404)
        marker = directory / 'shared/control/maintenance'
        marker.touch()
        request('/api/v1/auth/csrf', 503)
        request('/healthz')
        marker.unlink()
        request('/api/v1/auth/csrf')
        level = run(command + ['exec', '-T', 'db', 'psql', '-U', 'postgres', '-d', 'shg', '-At',
                               '-c', 'SELECT max(version::int) FROM flyway_schema_history WHERE success'])
        assert level == '20'
        print('Production-template smoke passed: V20, image health, secure cookie forwarding, host rejection, hidden management and maintenance/recovery. No business records seeded.')
    except Exception:
        print(run(command + ['logs', '--tail', '20', 'web'], check=False))
        raise
    finally:
        if project.startswith('shg-release-smoke-'):
            run(command + ['down', '--volumes', '--remove-orphans'], check=False)
            run(['docker', 'image', 'rm', web], check=False)
            if directory.parent == ROOT / '.local' and directory.name == project and not directory.is_symlink():
                shutil.rmtree(directory, ignore_errors=True)


if __name__ == '__main__':
    main()
