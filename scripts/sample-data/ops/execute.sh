#!/usr/bin/env bash
set -euo pipefail
umask 077
trap '' HUP
cd -- "$(dirname -- "$0")/.."
# SSH disconnects must not signal the Compose client or release its host lock.
exec setsid --wait node src/host.mjs "$@"
