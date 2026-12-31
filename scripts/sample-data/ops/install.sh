#!/usr/bin/env bash
# Install a fresh operator-owned copy, never into the rolling application tree.
# Usage: bash ops/install.sh /absolute/private/host.json /absolute/new/location
set -euo pipefail
umask 077
cd -- "$(dirname -- "$0")/.."
[[ $# == 2 && $1 == /* && $2 == /* && -f $1 && ! -e $2 && ! -L $2 ]]
[[ $(realpath -- "$1") == "$1" && $(realpath -m -- "$2") == "$2" ]]
[[ $(node -p 'process.versions.node.split(".")[0]') == 24 ]]
command -v flock >/dev/null
command -v setsid >/dev/null
dest=$2
mkdir -m 755 -- "$dest"
install -d -m 755 "$dest/ops"
install -m 644 package*.json compose.{tool,run,samples}.yaml "$dest"
install -m 755 ops/*.sh "$dest/ops"
cp -R src edge sql scripts "$dest/"
chmod -R a+rX "$dest"/{src,edge,sql,scripts}
cd "$dest"
(umask 022; npm ci --omit=dev --ignore-scripts --no-audit --no-fund)
install -m 600 "$1" "$dest/ops/host.json"
node --input-type=module -e 'import {loadHost} from "./src/host.mjs"; await loadHost()'
