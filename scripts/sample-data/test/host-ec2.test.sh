#!/usr/bin/env bash
# Linux Compose rendering only. No running daemon, pulls or real release files.
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
export RUNTIME_DIR=$temp/runtime STATE_DIR=$temp/state COMPOSE_PROJECT=test-release NGINX_SERVICE=nginx
export LMS_STATE_DIR=$STATE_DIR/campus LMS_LEGACY_IMAGE_ID=sha256:legacy
mkdir -p "$RUNTIME_DIR" "$LMS_STATE_DIR/sample-catalog" "$STATE_DIR/stale"
printf '%s\n' '[{"score":8}]' > "$LMS_STATE_DIR/enrollments.json"
printf '%s\n' '{"version":"v1"}' > "$LMS_STATE_DIR/sample-catalog/active.json"
mkdir "$RUNTIME_DIR/infra"
cp ../../infra/compose.yaml "$RUNTIME_DIR/infra/"
cp ../../compose.yaml "$RUNTIME_DIR/"
COMPOSE_FILES=(compose.yaml "$root/compose.samples.yaml")
COMPOSE_ENV_FILE=$temp/env
cat > "$temp/env" <<EOF
SAMPLE_CAMPUS=$LMS_STATE_DIR
LMS_SAMPLE_KEY=fixture
LMS_PORTAL_ORIGIN=https://example.test
LMS_PORTAL_HASH=fixture
LMS_PORTAL_STAFF_HASH=fixture
EOF
source "$root/ops/check-campus.sh"
validate() (
    verify_handoff "$root" "$STATE_DIR" "$LMS_STATE_DIR" test-release nginx
)
render() {
    jq -n --arg image "$1" --arg source "$2" '
      {services:{mock:{image:$image,environment:{LMS_STATE_FILE:"/campus/enrollments.json"},
       volumes:[{type:"bind",source:$source,target:"/campus",bind:{create_host_path:false}}]}}}' \
        > "$RUNTIME_DIR/compose.release.yaml"
}
# Same generated override as ec2-release.sh build_overlay, always appended last.
render mock:v1 "$LMS_STATE_DIR"
validate
printf '%s\n' '[{"score":9}]' > "$LMS_STATE_DIR/enrollments.json"
render mock:v2 "$LMS_STATE_DIR"
validate
render rikkei-cd-local-mock:previous "$LMS_STATE_DIR"
validate
jq -e '.[0].score==9' "$LMS_STATE_DIR/enrollments.json" >/dev/null
jq -e '.version=="v1"' "$LMS_STATE_DIR/sample-catalog/active.json" >/dev/null
render mock:v2 "$STATE_DIR/stale"
if validate; then exit 1; fi
render mock:v2 "$LMS_STATE_DIR"
printf 'SAMPLE_CAMPUS=%s\n' "$STATE_DIR/stale" >> "$temp/env"
if validate; then exit 1; fi
COMPOSE_FILES=("$root/../../compose.yaml")
if validate; then exit 1; fi
echo 'EC2 Campus release and rollback handoff checks passed.'
