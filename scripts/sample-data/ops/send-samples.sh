#!/usr/bin/env bash
set +x
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
[[ $SAMPLE_HOST =~ ^[A-Za-z0-9][A-Za-z0-9.-]*$ && $SAMPLE_USER =~ ^[a-z_][a-z0-9_-]*$ ]]
[[ -n $SAMPLE_SSH_PRIVATE_KEY && -n $SAMPLE_SSH_KNOWN_HOSTS ]]
tempdir=$(mktemp -d)
trap 'rm -rf -- "$tempdir"' EXIT
printf '%s\n' "$SAMPLE_SSH_PRIVATE_KEY" > "$tempdir/key"
printf '%s\n' "$SAMPLE_SSH_KNOWN_HOSTS" > "$tempdir/known_hosts"
unset SAMPLE_SSH_PRIVATE_KEY SAMPLE_SSH_KNOWN_HOSTS
payload=$(node src/dispatch.mjs prove)
unset ACTIONS_ID_TOKEN_REQUEST_TOKEN ACTIONS_ID_TOKEN_REQUEST_URL SAMPLE_INPUT
ssh -T -F /dev/null -o BatchMode=yes -o StrictHostKeyChecking=yes \
  -o GlobalKnownHostsFile=/dev/null -o "UserKnownHostsFile=$tempdir/known_hosts" \
  -o IdentitiesOnly=yes -o IdentityAgent=none -o ClearAllForwardings=yes \
  -i "$tempdir/key" "$SAMPLE_USER@$SAMPLE_HOST" samples <<< "$payload"
