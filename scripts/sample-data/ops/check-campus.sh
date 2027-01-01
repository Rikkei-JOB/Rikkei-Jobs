#!/usr/bin/env bash
# Validate the operator's current AND next rollout while holding deploy.lock.
# Never print the rendered Compose environment.
set -euo pipefail

verify_handoff() {
    local root=$1 state=$2 campus=$3 project=$4 proxy=$5 file
    [[ $STATE_DIR == "$state" && $COMPOSE_PROJECT == "$project" &&
       ${NGINX_SERVICE:-nginx} == "$proxy" && ${LMS_STATE_DIR:-} == "$campus" &&
       -n ${LMS_LEGACY_IMAGE_ID:-} && ${COMPOSE_FILES[-1]} == "$root/compose.samples.yaml" ]] || return 1
    cd -- "$RUNTIME_DIR" || return 1
    local -a compose=(docker compose --project-directory "$RUNTIME_DIR" --project-name "$project")
    if [[ -n ${COMPOSE_ENV_FILE:-} ]]; then
        compose+=(--env-file "$COMPOSE_ENV_FILE")
    fi
    for file in "${COMPOSE_FILES[@]}"; do
        [[ $file != *compose.release.yaml ]] || return 1
        compose+=(-f "$file")
    done
    # Check the defaults used by deploy first. Its generated overlay must
    # preserve the same mount and UID both on rollout and on rollback.
    for file in base effective; do
        if [[ $file == effective ]]; then
            compose+=(-f "$RUNTIME_DIR/compose.release.yaml")
        fi
        "${compose[@]}" config --format json | jq -e --arg path "$campus" '
            .services.mock | .user == "10001:10001" and
            .environment.LMS_STATE_FILE == "/campus/enrollments.json" and
            ([.volumes[] | select(.target == "/campus")] | length == 1 and
              .[0].type == "bind" and .[0].source == $path and .[0].read_only != true)
        ' >/dev/null || return 1
    done
}

if [[ ${BASH_SOURCE[0]} == "$0" ]]; then
    root=$(cd -- "$(dirname -- "$0")/.." && pwd -P)
    # Same root-owned file used by the EC2 deploy command. No path override.
    # shellcheck source=/dev/null
    source /etc/rikkei-jobs/release.conf
    verify_handoff "$root" "$@"
fi
