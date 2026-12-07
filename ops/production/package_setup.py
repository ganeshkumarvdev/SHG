"""Package reviewed server setup files, public key and hashes; never a private key."""
import hashlib
import io
from pathlib import Path
import re
import tarfile

root = Path(__file__).resolve().parents[2]
files = {}
for name in ('compose.yml', 'control.py', 'ssh-entrypoint.py', 'restrict-key.py', 'restore-check.py',
             'test_control.py', 'admin-setup.sh', 'host-http.conf', 'nammashg-backup.service',
             'nammashg-backup.timer', 'backup-environment.example.json', 'README.md'):
    files[name] = (root / 'ops/production' / name).read_bytes().replace(b'\r\n', b'\n')
for name in ('init.sh', 'grant-runtime.sh'):
    files['postgres/' + name] = (root / 'ops/postgres' / name).read_bytes().replace(b'\r\n', b'\n')
files['deploy-key.pub'] = (Path.home() / '.ssh/nammashg_deploy.pub').read_bytes().strip() + b'\n'
if not files['deploy-key.pub'].startswith(b'ssh-ed25519 '):
    raise ValueError('Expected the dedicated public key, not a private key')
source = (root / 'backend/src/main/java/org/shg/authorization/domain/Permission.java').read_text(encoding='utf-8')
catalog = [value.strip() for value in source.split('public enum Permission {', 1)[1].split('}', 1)[0].split(',')]
if not all(re.fullmatch('[A-Z_]+', value) for value in catalog):
    raise ValueError('Review permission catalog before packaging bootstrap choices')
files['permissions.txt'] = (','.join(catalog) + '\n').encode('ascii')
files['SETUP_SHA256SUMS'] = ''.join(hashlib.sha256(data).hexdigest() + '  ' + name + '\n'
                                 for name, data in sorted(files.items())).encode('ascii')
destination = root / '.local/production-setup.tar.gz'
destination.parent.mkdir(exist_ok=True)
with tarfile.open(destination, 'w:gz') as archive:
    for name, data in files.items():
        item = tarfile.TarInfo(name)
        item.size = len(data)
        item.mode = 0o644
        archive.addfile(item, io.BytesIO(data))
print('Prepared setup bundle with public key only; no private keys, passwords or application data.')
