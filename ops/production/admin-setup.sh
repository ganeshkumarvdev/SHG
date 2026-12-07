#!/bin/sh
# Run interactively as agent, from /home/agent/SHG, once the prepared files are reviewed.
set -eu
[ "$(pwd -P)" = /home/agent/SHG ] || { echo 'Run from /home/agent/SHG'; exit 1; }
python3 control.py initialize
sudo -v
sudo install -d -o 10001 -g 10001 -m 0700 /home/agent/SHG/shared/evidence
target=/etc/nginx/conf.d/shg.gkbuilds.in.conf
if sudo test -e "$target"; then
    echo 'SHG virtual host already exists; refusing to overwrite it. Review it before continuing.'
    exit 1
fi
sudo install -m 0644 host-http.conf "$target"
if ! sudo nginx -t; then
    # Only the exact new file installed above is removed; other virtual hosts are untouched.
    sudo rm -- "$target"
    exit 1
fi
sudo systemctl reload nginx
# Existing Certbot installation manages this one hostname and asks for required consent locally.
sudo certbot --nginx --redirect -d shg.gkbuilds.in
sudo nginx -t
sudo systemctl reload nginx
sudo install -m 0644 nammashg-backup.service /etc/systemd/system/nammashg-backup.service
sudo install -m 0644 nammashg-backup.timer /etc/systemd/system/nammashg-backup.timer
sudo systemctl daemon-reload
echo 'SHG HTTPS prepared. Backup timer is installed but NOT enabled until off-server configuration is verified.'
echo 'No Docker applications or databases were started by this setup script.'
