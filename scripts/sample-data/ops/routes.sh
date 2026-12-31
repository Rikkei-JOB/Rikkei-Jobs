#!/usr/bin/env bash
# Installed by the operator. The proxy must import /etc/jobs-samples/routes/*.<suffix>.
# Called under the host routing lock, never from request parameters.
set -euo pipefail
umask 022
action=$1
name=$2
port=${3:-0}
base=/etc/jobs-samples
read -r domain < "$base/domain"
read -r proxy < "$base/proxy"
[[ $name =~ ^jobs-[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}-g[1-9][0-9]{0,9}$ ]]
[[ $domain =~ ^[a-z0-9]+([.-][a-z0-9]+)+$ ]]
case "$proxy" in
  nginx) template=sample-run.nginx.conf; suffix=conf; check=(nginx -t); reload=(nginx -s reload);;
  caddy) template=sample-run.caddy; suffix=caddy; check=(caddy validate --config /etc/caddy/Caddyfile); reload=(caddy reload --config /etc/caddy/Caddyfile);;
  *) exit 2;;
esac
route="$base/routes/$name.$suffix"
[[ ! -L "$route" && ! -L "$base/routes" ]]
case "$action" in
  add)
    [[ $port =~ ^[1-9][0-9]{0,4}$ && $port -le 65535 && ! -e "$route" ]]
    getent hosts "$name.$domain" >/dev/null
    openssl x509 -in "$base/tls/fullchain.pem" -noout -checkend 60 >/dev/null
    openssl x509 -in "$base/tls/fullchain.pem" -noout -checkhost "$name.$domain" | grep -q 'does match'
    tmp=$(mktemp "$base/routes/.route.XXXXXX")
    trap 'rm -f -- "$tmp"' EXIT
    sed -e "s/@HOST@/$name.$domain/g" -e "s/@PORT@/$port/g" "$base/$template" > "$tmp"
    chmod 644 "$tmp"
    mv -- "$tmp" "$route"
    ;;
  remove)
    if [[ $proxy == nginx ]]; then
      # nginx -s only sends a signal. Old workers can keep using the former
      # upstream on existing connections until graceful shutdown completes.
      read -r master < /run/nginx.pid
      [[ $master =~ ^[1-9][0-9]*$ ]]
      old_workers=$(pgrep -P "$master" -f '^nginx: worker process')
    fi
    rm -f -- "$route"
    ;;
  *) exit 2;;
esac
if ! "${check[@]}" || ! "${reload[@]}"; then
  rm -f -- "$route"
  exit 1
fi
if [[ $action == remove && $proxy == nginx ]]; then
  for ((attempt=0; attempt<65; attempt++)); do
    live=0
    for pid in $old_workers; do
      if [[ -d /proc/$pid ]]; then live=1; break; fi
    done
    if ((live == 0)) && pgrep -P "$master" -f '^nginx: worker process$' >/dev/null; then
      exit 0
    fi
    sleep 1
  done
  exit 1
fi
