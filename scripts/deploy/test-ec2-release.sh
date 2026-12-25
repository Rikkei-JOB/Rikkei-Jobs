#!/usr/bin/env bash
set -euo pipefail

directory=$(cd -- "$(dirname -- "$0")" && pwd)
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
export FIXTURE_DIR="$temp"
mkdir -p "$temp/bin" "$temp/runtime" "$temp/containers" "$temp/cache"
touch "$temp/runtime/compose.yaml" "$temp/commands"
export PATH="$temp/bin:$PATH"
export RIKKEI_RELEASE_CONFIG="$temp/config"
cat > "$RIKKEI_RELEASE_CONFIG" <<'CONF'
RUNTIME_DIR="$FIXTURE_DIR/runtime"
STATE_DIR="$FIXTURE_DIR/state"
COMPOSE_PROJECT=test-release
COMPOSE_FILES=(compose.yaml)
PUBLIC_URL=https://example.test
MIN_FREE_MIB=0
READY_TIMEOUT=0
CONF

cat > "$temp/bin/docker" <<'DOCKER'
#!/usr/bin/env bash
set -euo pipefail
printf 'docker %s\n' "$*" >> "$FIXTURE_DIR/commands"
case "$1:$2" in
    exec:-i)
        [[ $3 == mock && $4 == node && $5 == - ]]
        cat >/dev/null
        case "$6" in
            snapshot) cat "$FIXTURE_DIR/live-campus.json" ;;
            restore) touch "$FIXTURE_DIR/replayed" ;;
            *) exit 1 ;;
        esac
        ;;
    image:tag)
        printf '%s\n' "$3" > "$FIXTURE_DIR/cache/${4//[:\/]/_}"
        ;;
    image:inspect)
        image=${*: -1}
        key=${image//[:\/@]/_}
        [[ -f "$FIXTURE_DIR/cache/$key" ]] || exit 1
        if [[ $4 == '{{.Os}}/{{.Architecture}}' ]]; then
            case "$(uname -m)" in
                x86_64) echo linux/amd64 ;;
                aarch64|arm64) echo linux/arm64 ;;
            esac
        else
            cat "$FIXTURE_DIR/cache/$key"
        fi
        ;;
    pull:--platform)
        [[ ${FIXTURE_FAILURE:-} != pull ]] || exit 1
        image=${*: -1}
        printf 'sha256:%s\n' "${image: -1}" > "$FIXTURE_DIR/cache/${image//[:\/@]/_}"
        ;;
    inspect:--format)
        if [[ $3 == '{{.Image}}' ]]; then
            cat "$FIXTURE_DIR/containers/$4"
        elif [[ ${FIXTURE_FAILURE:-} == readiness && $4 == identity-service ]]; then
            echo unhealthy
        else
            echo healthy
        fi
        ;;
    compose:--project-directory)
        overlay=''
        while [[ $1 != config && $1 != ps && $1 != up && $1 != exec && $1 != restart ]]; do
            if [[ $1 == -f ]]; then overlay=$2; shift; fi
            shift
        done
        case "$1" in
            config) jq -e '.services | length == 11' "$overlay" >/dev/null ;;
            ps) printf '%s\n' "$3" ;;
            up)
                service=${*: -1}
                image=$(jq -er --arg service "$service" '.services[$service].image' "$overlay")
                cat "$FIXTURE_DIR/cache/${image//[:\/@]/_}" > "$FIXTURE_DIR/containers/$service"
                ;;
            exec)
                case "$4" in
                    sh)
                        printf 'partial backup\n'
                        [[ ${FIXTURE_FAILURE:-} != backup ]] || exit 1
                        ;;
                    pg_restore) cat >/dev/null ;;
                    nginx) : ;;
                    *) exit 1 ;;
                esac
                ;;
            restart) : ;;
        esac
        ;;
    *) exit 1 ;;
esac
DOCKER

cat > "$temp/bin/curl" <<'CURL'
#!/usr/bin/env bash
set -euo pipefail
url=${*: -1}
printf 'curl %s\n' "$url" >> "$FIXTURE_DIR/commands"
while [[ $1 != --output ]]; do shift; done
if [[ $url == */login* ]]; then echo '<html>' > "$2"; else echo '{}' > "$2"; fi
printf 200
CURL
chmod +x "$temp/bin/"*

sha=$(printf '%040d' 1)
case "$(uname -m)" in
    x86_64) platform=linux/amd64 ;;
    aarch64|arm64) platform=linux/arm64 ;;
esac
while read -r service; do
    printf 'sha256:old\n' > "$temp/containers/$service"
done < <(jq -r '.[].service' "$directory/release-services.json")

release() {
    local number=$1 digit=$2
    jq -n --slurpfile catalog "$directory/release-services.json" --arg sha "$sha" \
        --arg platform "$platform" --arg digit "$digit" --argjson run "$number" '
        {schema_version: 1, repository: "rikkei-job/rikkei-jobs", git_sha: $sha,
         ci_run_id: $run, ci_run_attempt: 1, platform: $platform,
         images: ($catalog[0] | map({key: .service,
            value: ("ghcr.io/rikkei-job/rikkei-jobs-" + .service + "@sha256:" + ($digit * 64))})
            | from_entries)}'
}

ec2() {
    bash "$directory/ec2-release.sh" "$@"
}

make_request() {
    local number=$1 digit=$2 migration=$3
    release "$number" "$digit" > "$temp/release.json"
    ec2 status | jq '.baseline' > "$temp/baseline.json"
    jq -n --slurpfile baseline "$temp/baseline.json" --slurpfile release "$temp/release.json" \
        --argjson migration_backup_required "$migration" '
        {expected_baseline: $baseline[0], release: $release[0], migration_backup_required: $migration_backup_required}
    ' > "$temp/request.json"
}

reject_apply() {
    if ec2 apply < "$temp/request.json" > "$temp/failure.log" 2>&1; then
        echo 'Expected release rejection.' >&2
        exit 1
    fi
}

assert_no_rollout() {
    if grep -q ' up -d ' "$temp/commands"; then
        echo 'Container changed before preflight completed.' >&2
        exit 1
    fi
}

ec2 baseline "$sha"
make_request 1 a true
FIXTURE_FAILURE=pull reject_apply
assert_no_rollout
FIXTURE_FAILURE=backup reject_apply
assert_no_rollout
FIXTURE_FAILURE=readiness reject_apply
jq -e '.phase == "applying" and .active_service == "identity-service"' "$temp/state/deployment.json" >/dev/null
jq -e '.release_id | startswith("baseline-")' "$temp/state/current.json" >/dev/null

cp "$temp/request.json" "$temp/interrupted.json"
make_request 2 b false
reject_apply
grep -q 'Resume the current release' "$temp/failure.log"
mv "$temp/interrupted.json" "$temp/request.json"
web_image=$(jq -er '.release.images.web' "$temp/request.json")
rm -f -- "$temp/cache/${web_image//[:\/@]/_}"
ec2 apply < "$temp/request.json" > "$temp/result.log"
grep -q '11 containers recreated' "$temp/result.log"
jq -e '.release_id == "1-1"' "$temp/state/current.json" >/dev/null

# A stale request must fail. A fresh request for the same release is a no-op.
reject_apply
grep -q 'baseline changed' "$temp/failure.log"
make_request 1 a false
: > "$temp/commands"
ec2 apply < "$temp/request.json" > "$temp/result.log"
assert_no_rollout
grep -q '0 containers recreated' "$temp/result.log"

rollback_tag=$(jq -er '.previous.images.web' "$temp/state/deployment.json")
rollback_image="$temp/cache/${rollback_tag//[:\/@]/_}"
mv "$rollback_image" "$temp/rollback-image"
if ec2 rollback --schema-compatible > "$temp/failure.log" 2>&1; then
    echo 'Rollback must reject a missing image.' >&2
    exit 1
fi
assert_no_rollout
mv "$temp/rollback-image" "$rollback_image"
ec2 rollback --schema-compatible > "$temp/result.log"
jq -e '.phase == "rolled_back"' "$temp/state/deployment.json" >/dev/null
jq -e '.release_id | startswith("baseline-")' "$temp/state/current.json" >/dev/null
while read -r service; do
    [[ $(cat "$temp/containers/$service") == sha256:old ]]
done < <(jq -r '.[].service' "$directory/release-services.json")

echo 'EC2 release checks passed.'

# The legacy mock can receive new grades while the first release is being prepared.
cat >> "$RIKKEI_RELEASE_CONFIG" <<'CONF'
LMS_STATE_DIR="$FIXTURE_DIR/campus"
LMS_LEGACY_IMAGE_ID=sha256:old
CONF
mkdir "$temp/campus"
make_request 3 c true
: > "$temp/commands"
reject_apply
grep -q 'Missing Campus' "$temp/failure.log"
echo '[{"lmsUserId":"s1","courseId":"js","enrolledAt":"2026-12-24","score":7}]' > "$temp/campus/enrollments.json"
jq -c '.[0].score = 8' "$temp/campus/enrollments.json" > "$temp/live-campus.json"
reject_apply
grep -q 'Campus changed' "$temp/failure.log"
assert_no_rollout
cp "$temp/live-campus.json" "$temp/campus/enrollments.json"
ec2 apply < "$temp/request.json" > "$temp/result.log"
jq -e --arg dir "$temp/campus" '
    .services.mock.environment.LMS_STATE_FILE == "/campus/enrollments.json"
    and .services.mock.volumes[0].source == $dir
    and .services.mock.volumes[0].target == "/campus"
' "$temp/runtime/compose.release.yaml" >/dev/null
[[ ! -e $temp/replayed ]]
ec2 rollback --schema-compatible > "$temp/result.log"
[[ -f $temp/replayed ]]
echo 'Campus cutover and rollback checks passed.'
