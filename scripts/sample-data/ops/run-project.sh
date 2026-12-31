#!/bin/sh
# Invoke only inside the generation-scoped runner as the file owner.
set -eu
umask 077
[ "$#" -eq 2 ] && [ "$1" = "${RUN_ID:?}" ] && [ "$2" = "${GENERATION:?}" ] || exit 64
[ "$(id -u)" = 10001 ] || exit 77
cd /tool
exec node src/runs/seed-project.mjs "$1" "$2"
