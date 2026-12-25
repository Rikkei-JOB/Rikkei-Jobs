#!/usr/bin/env bash
# Dollar variables in single-quoted programs belong to jq or the container shell.
# shellcheck disable=SC2016
set -euo pipefail
umask 077

directory=$(cd -- "$(dirname -- "$0")" && pwd)
config=${RIKKEI_RELEASE_CONFIG:-/etc/rikkei-jobs/release.conf}
# This file and the installed scripts are owned by the EC2 operator.
# shellcheck source=/dev/null
source "$config"
: "${RUNTIME_DIR:?}" "${COMPOSE_PROJECT:?}" "${STATE_DIR:?}" "${PUBLIC_URL:?}"
: "${COMPOSE_FILES[0]:?}"
[[ $PUBLIC_URL == https://* ]] || { echo 'PUBLIC_URL must use HTTPS.' >&2; exit 2; }

mkdir -p -- "$STATE_DIR"
exec 9>"$STATE_DIR/deploy.lock"
flock -n 9 || { echo 'Another deployment owns the EC2 lock.' >&2; exit 1; }
cd -- "$RUNTIME_DIR"

compose=(docker compose --project-directory "$RUNTIME_DIR" --project-name "$COMPOSE_PROJECT")
if [[ -n ${COMPOSE_ENV_FILE:-} ]]; then
    compose+=(--env-file "$COMPOSE_ENV_FILE")
fi
for file in "${COMPOSE_FILES[@]}"; do
    compose+=(-f "$file")
done

current="$STATE_DIR/current.json"
journal="$STATE_DIR/deployment.json"
overlay="$RUNTIME_DIR/compose.release.yaml"
temp=$(mktemp -d "$STATE_DIR/work.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT

die() {
    printf '%s\n' "$*" >&2
    exit 1
}

atomic_write() {
    local output=$1 pending
    shift
    pending=$(mktemp "$output.XXXXXX")
    if ! "$@" > "$pending"; then
        rm -f -- "$pending"
        return 1
    fi
    mv -f -- "$pending" "$output"
}

running_id() {
    local container
    container=$("${compose[@]}" ps -q "$1")
    [[ -n $container && $container != *$'\n'* ]] || return 1
    docker inspect --format '{{.Image}}' "$container"
}

assert_running() {
    local snapshot=$1 service expected
    for service in "${services[@]}"; do
        expected=$(jq -er --arg service "$service" '.image_ids[$service]' "$snapshot")
        [[ $(running_id "$service") == "$expected" ]] || die "Running image changed for $service."
    done
}

capture_baseline() {
    local sha=${1:-} service id tag release_id
    [[ ! -e $current && ! -e $journal ]] || die 'A deploy baseline already exists.'
    [[ -z $sha || $sha =~ ^[a-f0-9]{40}$ ]] || die 'Invalid baseline commit.'
    release_id="baseline-$(date -u +%Y%m%d%H%M%S)"
    for service in "${services[@]}"; do
        id=$(running_id "$service") || die "No running container for $service."
        tag="rikkei-cd-local-$service:$release_id"
        docker image tag "$id" "$tag"
        jq -nc --arg service "$service" --arg id "$id" --arg tag "$tag" '$ARGS.named'
    done > "$temp/baseline.jsonl"
    atomic_write "$current" jq -s --arg sha "$sha" --arg release_id "$release_id" '
        {release_id: $release_id, git_sha: (if $sha == "" then null else $sha end),
         images: (map({key: .service, value: .tag}) | from_entries),
         image_ids: (map({key: .service, value: .id}) | from_entries)}
    ' "$temp/baseline.jsonl"
}

save_previous_images() {
    local service id tag release_id
    release_id=$(jq -er '.release_id' "$current")
    for service in "${services[@]}"; do
        id=$(jq -er --arg service "$service" '.image_ids[$service]' "$current")
        tag="rikkei-cd-local-$service:$release_id"
        docker image tag "$id" "$tag"
        jq -nc --arg key "$service" --arg value "$tag" '$ARGS.named'
    done > "$temp/previous-images.jsonl"
    jq --slurpfile images "$temp/previous-images.jsonl" '
        .published_images = (.published_images // .images) | .images = ($images | from_entries)
    ' "$current"
}

build_overlay() {
    local target=$1
    jq --arg campus "${LMS_STATE_DIR:-}" '
        {services: (.images | map_values({image: .}))}
        | if $campus == "" then . else
            .services.mock.environment.LMS_STATE_FILE = "/campus/enrollments.json"
            | .services.mock.volumes = [{type: "bind", source: $campus, target: "/campus",
                                        bind: {create_host_path: false}}]
          end
    ' "$target" > "$temp/compose.release.yaml"
    "${compose[@]}" -f "$temp/compose.release.yaml" config --quiet
}

campus_snapshot() {
    local container
    container=$("${compose[@]}" ps -q mock)
    docker exec -i "$container" node - snapshot < "$directory/campus-enrollments.js" > "$temp/enrollments.json"
    jq -e 'type == "array" and all(.[]; .lmsUserId and .courseId and .enrolledAt)' "$temp/enrollments.json" >/dev/null
}

stage_campus() {
    : "${LMS_STATE_DIR:?}" "${LMS_LEGACY_IMAGE_ID:?}"
    [[ $(running_id mock) == "$LMS_LEGACY_IMAGE_ID" ]] || die 'Snapshot requires the original in-memory mock.'
    campus_snapshot
    local file="$LMS_STATE_DIR/enrollments.json"
    if [[ -e $file ]]; then
        [[ -f $file && ! -L $file ]] || die 'Invalid Campus snapshot path.'
        jq -e --slurpfile next "$temp/enrollments.json" '
            (map([.lmsUserId,.courseId]) - ($next[0] | map([.lmsUserId,.courseId]))) == []
        ' "$file" >/dev/null || die 'Snapshot would lose existing enrollments.'
    fi
    mkdir -p "$STATE_DIR/backups"
    install -m 0600 "$temp/enrollments.json" "$(mktemp "$STATE_DIR/backups/campus.XXXXXX")"
    # The production mock runs as node (1000:1000). Keep its directory on the state filesystem.
    install -d -m 0700 -o 1000 -g 1000 "$LMS_STATE_DIR"
    chown 1000:1000 "$temp/enrollments.json"
    mv -T "$temp/enrollments.json" "$file"
    jq -r '"Staged \(length) enrollments."' "$file"
}

check_campus() {
    local file="$LMS_STATE_DIR/enrollments.json"
    [[ -f $file && ! -L $file ]] || die 'Missing Campus enrollment file.'
    jq -e 'type == "array"' "$file" >/dev/null
    if [[ $(running_id mock) == "${LMS_LEGACY_IMAGE_ID:?}" ]]; then
        campus_snapshot
        cmp -s "$file" "$temp/enrollments.json" || die 'Campus changed. Pause writes and repeat stage-campus.'
    fi
}

verify_backup() {
    local backup=$1
    "${compose[@]}" exec -T "${POSTGRES_SERVICE:-postgres}" pg_restore -l < "$backup" >/dev/null
}

backup_database() {
    local release_id=$1 backup
    mkdir -p -- "$STATE_DIR/backups"
    backup="$STATE_DIR/backups/pre-$release_id.dump"
    # Expand the database environment variables inside the PostgreSQL container.
    "${compose[@]}" exec -T "${POSTGRES_SERVICE:-postgres}" sh -ec \
        'exec pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$temp/database.dump" || return 1
    verify_backup "$temp/database.dump" || return 1
    mv -f -- "$temp/database.dump" "$backup" || return 1
    printf '%s\n' "$backup"
}

local_platform() {
    case "$(uname -m)" in
        x86_64) echo linux/amd64 ;;
        aarch64|arm64) echo linux/arm64 ;;
        *) die 'Unsupported EC2 architecture.' ;;
    esac
}

resolve_target() {
    local release=$1 platform=$2 release_id=$3 service image id
    for service in "${services[@]}"; do
        image=$(jq -er --arg service "$service" '.images[$service]' "$release")
        if ! id=$(docker image inspect --format '{{.Id}}' "$image" 2>/dev/null); then
            docker pull --platform "$platform" "$image" >&2
            id=$(docker image inspect --format '{{.Id}}' "$image")
        fi
        [[ $(docker image inspect --format '{{.Os}}/{{.Architecture}}' "$image") == "$platform" ]] \
            || die "Wrong image platform for $service."
        jq -nc --arg key "$service" --arg value "$id" '$ARGS.named'
    done > "$temp/image-ids.jsonl"
    jq --arg release_id "$release_id" --slurpfile ids "$temp/image-ids.jsonl" '
        {release_id: $release_id, git_sha, images, image_ids: ($ids | from_entries)}
    ' "$release"
}

ready() {
    local service=$1 container health
    container=$("${compose[@]}" ps -q "$service")
    [[ -n $container ]] || return 1
    health=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$container")
    case "$health" in
        healthy) return 0 ;;
        none) ;;
        *) return 1 ;;
    esac
    case "$service" in
        mock)
            docker exec "$container" node -e 'fetch("http://127.0.0.1:9000/lms-demo/session").then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))'
            ;;
        web)
            docker exec "$container" node -e 'fetch("http://127.0.0.1:3000/login").then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))'
            ;;
        *)
            docker exec "$container" sh -ec 'wget -q -O /dev/null "http://127.0.0.1:$SERVER_PORT/actuator/health"'
            ;;
    esac
}

wait_ready() {
    local service=$1 deadline=$((SECONDS + ${READY_TIMEOUT:-90}))
    until ready "$service"; do
        (( SECONDS < deadline )) || die "Readiness check failed for $service."
        sleep 2
    done
}

smoke() {
    local route type
    for route in '/login?tab=hr' /api/v1/public/jobs /lms-demo/session /api/v1/auth/google/config; do
        local code
        code=$(curl --fail --silent --show-error --max-time 20 --retry 3 \
            --retry-all-errors --output "$temp/body" --write-out '%{http_code}' "${PUBLIC_URL%/}$route")
        [[ $code == 200 ]] || die "Unexpected HTTP status for $route: $code."
        if [[ $route == /login* ]]; then
            grep -qi '<html' "$temp/body" || die "Invalid HTML for $route."
        else
            type=$(jq -er 'type' "$temp/body")
            [[ $type == object || $type == array ]] || die "Invalid JSON for $route."
        fi
        printf 'HTTP 200 %s\n' "$route"
    done
}

record_progress() {
    local service=$1
    atomic_write "$journal" jq --arg service "$service" '.active_service = $service |
        .touched_services |= (. + [$service] | unique)' "$journal"
}

rollout() {
    local target=$1 service expected
    local -a effective=("${compose[@]}" -f "$overlay")
    atomic_write "$overlay" cat "$temp/compose.release.yaml"
    for service in "${services[@]}"; do
        expected=$(jq -er --arg service "$service" '.image_ids[$service]' "$target")
        if [[ $(running_id "$service") != "$expected" ]]; then
            if [[ $service == mock && -n ${LMS_STATE_DIR:-} && $expected != "${LMS_LEGACY_IMAGE_ID:-}" ]]; then
                check_campus
            fi
            record_progress "$service"
            "${effective[@]}" up -d --no-deps --no-build --pull never --wait --wait-timeout 270 "$service"
        fi
        wait_ready "$service"
        if [[ $service == mock && -n ${LMS_STATE_DIR:-} && $expected == "${LMS_LEGACY_IMAGE_ID:-}" ]] &&
            jq -e '.touched_services | index("mock") != null' "$journal" >/dev/null; then
            docker exec -i "$("${compose[@]}" ps -q mock)" node - restore < "$directory/campus-enrollments.js"
        fi
    done
    if jq -e '.touched_services | length > 0' "$journal" >/dev/null; then
        # Existing gateway connections can outlive a backend container.
        if jq -e '.touched_services | any(. != "mock" and . != "web" and . != "api-gateway") and (index("api-gateway") == null)' "$journal" >/dev/null; then
            "${effective[@]}" restart --no-deps api-gateway
            wait_ready api-gateway
        fi
        "${effective[@]}" exec -T "${NGINX_SERVICE:-nginx}" nginx -t
        "${effective[@]}" exec -T "${NGINX_SERVICE:-nginx}" nginx -s reload
    fi
    assert_running "$target"
    smoke
}

apply() {
    local started=$SECONDS platform release_id phase=none backup='' migration
    [[ -f $current ]] || die 'Capture the EC2 baseline before enabling deploy.'
    cat > "$temp/request.json"
    jq -e --slurpfile baseline "$current" '
        .expected_baseline == $baseline[0] and (.migration_backup_required | type == "boolean")
    ' "$temp/request.json" >/dev/null || die 'EC2 baseline changed after planning or request is invalid.'
    jq -e '.release' "$temp/request.json" > "$temp/release.json"
    bash "$directory/release-manifest.sh" validate "$temp/release.json"
    platform=$(jq -er '.platform' "$temp/release.json")
    [[ $platform == "$(local_platform)" ]] || die 'Release platform does not match EC2.'
    release_id=$(jq -r '"\(.ci_run_id)-\(.ci_run_attempt)"' "$temp/release.json")
    migration=$(jq -r '.migration_backup_required' "$temp/request.json")
    if [[ -f $journal ]]; then
        phase=$(jq -er '.phase' "$journal")
    fi

    if [[ $phase == rolling_back ]]; then
        die 'Finish the interrupted rollback before applying a release.'
    elif [[ $phase == applying ]]; then
        [[ $(jq -er '.target.release_id' "$journal") == "$release_id" ]] \
            || die 'Resume the current release or roll it back before deploying another.'
        jq -e --slurpfile release "$temp/release.json" '.target.images == $release[0].images' "$journal" >/dev/null
        resolve_target "$temp/release.json" "$platform" "$release_id" > "$temp/target.json"
        jq -e --slurpfile target "$temp/target.json" '.target == $target[0]' "$journal" >/dev/null \
            || die 'Resolved images do not match the interrupted deployment.'
        build_overlay "$temp/target.json"
    elif [[ $(jq -er '.release_id' "$current") == "$release_id" ]]; then
        jq -e --slurpfile release "$temp/release.json" '
            (.published_images // .images) == $release[0].images
        ' "$current" >/dev/null
        assert_running "$current"
        smoke
        printf 'EC2 release %s already running (0 containers recreated).\n' "$release_id"
        return
    else
        if [[ $(jq -er '.release_id' "$current") != baseline-* ]] &&
            [[ $(jq -er '.git_sha' "$current") == "$(jq -er '.git_sha' "$temp/release.json")" ]]; then
            die 'This commit already has a deployed release.'
        fi
        assert_running "$current"
        local free_mib
        free_mib=$(df -Pm "$STATE_DIR" | awk 'NR == 2 {print $4}')
        (( free_mib >= ${MIN_FREE_MIB:-2048} )) || die 'Insufficient disk space on EC2.'
        resolve_target "$temp/release.json" "$platform" "$release_id" > "$temp/target.json"
        build_overlay "$temp/target.json"
        if [[ -n ${LMS_STATE_DIR:-} ]]; then check_campus; fi
        save_previous_images > "$temp/previous.json"
        if [[ $migration == true || $(jq -r '.git_sha' "$current") == null ]]; then
            backup=$(backup_database "$release_id") || die 'Database backup failed.'
        fi
        atomic_write "$journal" jq -n --arg backup "$backup" --slurpfile previous "$temp/previous.json" \
            --slurpfile target "$temp/target.json" '
            {phase: "applying", active_service: null, touched_services: [], backup: $backup,
             previous: $previous[0], target: $target[0]}
        '
    fi

    printf 'Applying EC2 release %s\n' "$release_id"
    rollout "$temp/target.json"
    atomic_write "$current" cat "$temp/target.json"
    atomic_write "$journal" jq '.phase = "complete" | .active_service = null' "$journal"
    local recreated
    recreated=$(jq '.touched_services | length' "$journal")
    printf 'EC2 release %s verified in %ss (%s containers recreated).\n' "$release_id" "$((SECONDS - started))" "$recreated"
}

rollback() {
    local service image expected
    [[ -s $journal ]] || die 'No recorded deployment to roll back.'
    [[ ${1:-} == --schema-compatible ]] || die 'Confirm schema compatibility before rollback.'
    jq -e '.phase == "applying" or .phase == "complete" or .phase == "rolling_back"' "$journal" >/dev/null \
        || die 'This deployment was already rolled back.'
    jq -e '.previous' "$journal" > "$temp/target.json"
    for service in "${services[@]}"; do
        image=$(jq -er --arg service "$service" '.images[$service]' "$temp/target.json")
        expected=$(jq -er --arg service "$service" '.image_ids[$service]' "$temp/target.json")
        [[ $(docker image inspect --format '{{.Id}}' "$image") == "$expected" ]] \
            || die "Rollback image missing or changed for $service."
    done
    build_overlay "$temp/target.json"
    atomic_write "$journal" jq '.phase = "rolling_back" | .active_service = null' "$journal"
    rollout "$temp/target.json"
    atomic_write "$current" cat "$temp/target.json"
    atomic_write "$journal" jq '.phase = "rolled_back" | .active_service = null' "$journal"
    echo 'EC2 rollback verified.'
}

mapfile -t services < <(jq -er '.[].service' "$directory/release-services.json")
(( ${#services[@]} == 11 )) || die 'Invalid EC2 service catalog.'

case "${1:-}" in
    stage-campus) stage_campus ;;
    baseline) capture_baseline "${2:-}" ;;
    status)
        [[ -s $current ]] || die 'EC2 baseline is missing.'
        if [[ -s $journal ]]; then
            jq -n --slurpfile baseline "$current" --slurpfile deployment "$journal" \
                '{baseline: $baseline[0], phase: $deployment[0].phase, pending_release_id: $deployment[0].target.release_id}'
        else
            jq '{baseline: ., phase: null, pending_release_id: null}' "$current"
        fi
        ;;
    apply) apply ;;
    rollback) rollback "${2:-}" ;;
    *) die 'Usage: ec2-release.sh baseline [SHA] | stage-campus | status | apply | rollback --schema-compatible' ;;
esac
