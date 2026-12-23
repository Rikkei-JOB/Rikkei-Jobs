#!/bin/bash
# Run as ubuntu from a reviewed checkout on the existing EC2 instance.
set -euo pipefail
cd "$(dirname "$0")/../.."
root=$HOME/rikkei
runtime=$root/releases/nt08-20261220
conf=$runtime/https.conf
status=/var/www/rikkei-acme/releases
test "$(id -un)" = ubuntu
(cd "$runtime" && sudo -n docker compose config --quiet)
python3 -m unittest discover -s scripts/deploy -p test_ec2.py
sudo -n systemd-analyze verify infra/deploy/rikkei-deploy.{service,timer}
sudo -n install -d -m 755 -o ubuntu -g ubuntu "$status"
if [[ ! -e "$status/current" ]]; then
  echo idle > "$status/current"
  chmod 644 "$status/current"
fi
install -d -m 700 "$root/cd"
if ! grep -Fq 'location = /.well-known/rikkei-release {' "$conf"; then
  backup=$(mktemp "$root/cd/https.conf.XXXXXX")
  cp "$conf" "$backup"
  # Nginx bind-mounts the individual file. Keep the inode unchanged.
  restore() {
    trap - ERR
    cat "$backup" > "$conf"
    sudo -n docker exec rikkei-nginx-1 nginx -s reload
    exit 1
  }
  trap restore ERR
  python3 - "$conf" <<'PY'
from pathlib import Path
import sys
path = Path(sys.argv[1])
text = path.read_text()
anchor = "  location / { proxy_pass $web; }"
if text.count(anchor) != 1:
    raise RuntimeError("Unknown HTTPS configuration")
path.write_text(text.replace(anchor, """  location = /.well-known/rikkei-release {
    alias /var/www/letsencrypt/releases/current;
    default_type text/plain;
    add_header Cache-Control "no-store" always;
  }
""" + anchor))
PY
  sudo -n docker exec rikkei-nginx-1 nginx -t
  sudo -n docker exec rikkei-nginx-1 nginx -s reload
  sleep 2
  curl --max-time 15 --retry 2 -fsS https://rikkei-jobs.duckdns.org/.well-known/rikkei-release | cmp - "$status/current"
  trap - ERR
fi
install -m 700 scripts/deploy/ec2.py "$root/cd/ec2.py.new"
mv "$root/cd/ec2.py.new" "$root/cd/ec2.py"
sudo -n install -m 644 infra/deploy/rikkei-deploy.{service,timer} /etc/systemd/system/
sudo -n systemctl daemon-reload
sudo -n systemctl enable --now rikkei-deploy.timer
sudo -n systemctl is-active rikkei-deploy.timer
