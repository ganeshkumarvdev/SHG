#!/usr/bin/env bash
set -euo pipefail
# The passphrase is provided to ssh-add through a private askpass pipe, never argv/logs.
: "${DEPLOY_SSH_KEY:?Configure repository secret}"
: "${DEPLOY_KEY_PASSPHRASE:?Configure repository secret}"
DEPLOY_KNOWN_HOSTS=${DEPLOY_KNOWN_HOSTS:-$(cat ops/production/known_hosts)}
: "${BACKEND_DIGEST:?}"
: "${WEB_DIGEST:?}"
: "${GITHUB_SHA:?}"
task_dir=$(mktemp -d)
cleanup() {
  if [ -n "${SSH_AGENT_PID:-}" ]; then ssh-agent -k >/dev/null 2>&1 || true; fi
  rm -f -- "$task_dir/key" "$task_dir/askpass" "$task_dir/known_hosts" "$task_dir/release.json"
  rmdir -- "$task_dir"
}
trap cleanup EXIT
chmod 700 "$task_dir"
printf '%s\n' "$DEPLOY_SSH_KEY" > "$task_dir/key"
printf '%s\n' "$DEPLOY_KNOWN_HOSTS" > "$task_dir/known_hosts"
cat > "$task_dir/askpass" <<'ASKPASS'
#!/bin/sh
printf '%s\n' "$DEPLOY_KEY_PASSPHRASE"
ASKPASS
chmod 600 "$task_dir/key" "$task_dir/known_hosts"
chmod 700 "$task_dir/askpass"
eval "$(ssh-agent -s)" >/dev/null
export SSH_ASKPASS="$task_dir/askpass" SSH_ASKPASS_REQUIRE=force DISPLAY=shg-ci
setsid ssh-add "$task_dir/key" </dev/null >/dev/null 2>&1
unset DEPLOY_SSH_KEY DEPLOY_KEY_PASSPHRASE
python3 - "$task_dir/release.json" <<'PY'
import json, os, re, sys
value = {'commit': os.environ['GITHUB_SHA'],
         'backend': 'ghcr.io/gk1106/shg-backend@' + os.environ['BACKEND_DIGEST'],
         'web': 'ghcr.io/gk1106/shg-web@' + os.environ['WEB_DIGEST']}
if not re.fullmatch('[0-9a-f]{40}', value['commit']):
    raise SystemExit('Invalid commit')
for kind in ('backend', 'web'):
    if not re.fullmatch('ghcr.io/gk1106/shg-' + kind + '@sha256:[0-9a-f]{64}', value[kind]):
        raise SystemExit('Invalid image digest')
with open(sys.argv[1], 'w') as output:
    json.dump(value, output)
PY
ssh -i "$task_dir/key" -o IdentitiesOnly=yes -o BatchMode=yes \
  -o StrictHostKeyChecking=yes -o UserKnownHostsFile="$task_dir/known_hosts" \
  -o ConnectTimeout=15 agent@66.116.250.218 deploy < "$task_dir/release.json"
