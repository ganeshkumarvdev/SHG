#!/usr/bin/env python3
"""Run interactively after setup: restrict ONLY the dedicated CI public key."""
import datetime
import os
from pathlib import Path
import shutil

root = Path(__file__).resolve().parent
key = (root / 'deploy-key.pub').read_text(encoding='ascii').strip().split()
if len(key) < 2 or key[0] != 'ssh-ed25519':
    raise SystemExit('Expected the dedicated Ed25519 public key')
needle = key[0] + ' ' + key[1]
path = Path.home() / '.ssh/authorized_keys'
lines = path.read_text(encoding='utf-8').splitlines()
if not any(needle in line for line in lines):
    raise SystemExit('Dedicated public key is not installed; no changes made')
backup = path.with_name('authorized_keys.before-shg-' + datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ'))
shutil.copyfile(str(path), str(backup))
os.chmod(str(backup), 0o600)
prefix = 'restrict,command="/usr/bin/python3 /home/agent/SHG/ssh-entrypoint.py" '
updated = [prefix + needle + ' nammashg-github-deploy' if needle in line else line for line in lines]
temporary = path.with_name('authorized_keys.shg-tmp')
temporary.write_text('\n'.join(updated) + '\n', encoding='utf-8')
os.chmod(str(temporary), 0o600)
temporary.replace(path)
print('Only the CI key is restricted. For password administration use ssh -o PubkeyAuthentication=no agent@66.116.250.218')
