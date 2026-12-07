#!/usr/bin/env python3
"""Forced SSH command for the dedicated CI key. No shell/PTY/file-transfer access."""
import os
from pathlib import Path
import subprocess
import sys

operation = os.environ.get('SSH_ORIGINAL_COMMAND', '')
if operation not in ('deploy', 'status'):
    print('This key permits only NammaSHG deploy/status operations.', file=sys.stderr)
    sys.exit(126)
sys.exit(subprocess.call(['/usr/bin/python3', str(Path(__file__).resolve().parent / 'control.py'), operation]))
