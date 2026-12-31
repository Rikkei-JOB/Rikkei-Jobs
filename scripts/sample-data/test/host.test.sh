#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
if [ ! -f ops/execute.sh ]; then echo 'missing execute.sh' >&2; exit 1; fi
if [ -n "${BASH_VERSION:-}" ]; then
    bash -n ops/execute.sh
    bash -n ops/install.sh
    sh -n ops/backup.sh
fi
if ! command -v flock >/dev/null; then
    MSYS_NO_PATHCONV=1 docker run --rm --network none -v "$(pwd -W):/tool:ro" -w /tool node:24-alpine sh test/host.test.sh
    exit
fi
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
export TEST_DIR="$temp"
deployExclusion() {
    touch "$temp/deploy.lock"
    exec 9>"$temp/deploy.lock"
    flock -n 9
    node test/support/host-probe.mjs denied
    started_while_deploying=$(wc -l < "$temp/started")
    test "$started_while_deploying" -eq 0
    flock -u 9
    node test/support/host-probe.mjs parallel
    independent_runs_started=$(wc -l < "$temp/started")
    test "$independent_runs_started" -eq 2
    flock -n 9
    flock -u 9
}
deployExclusion
node --test test/support/host-checks.mjs
