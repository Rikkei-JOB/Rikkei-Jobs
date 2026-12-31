#!/usr/bin/env bash
# Dedicated authorized_keys entry: restrict,command="/absolute/install/ops/sample-ssh.sh"
# In the private host.json add oidc.repository (owner/name), oidc.repositoryId
# (numeric string), oidc.subject (exact GitHub sub for this Environment).
# Grant actors by subject github-<numeric actor_id>, environments and permissions
# read, manage:run or write:shared. Keep stateDir private across upgrades.
# Empty sample-proof-* markers older than a day may be pruned by the operator.
set -euo pipefail
umask 077
[[ $# == 0 && ${SSH_ORIGINAL_COMMAND:-} == samples ]] || exit 2
trap '' HUP
cd "$(dirname "$0")/.."
exec setsid --wait node src/dispatch.mjs receive
