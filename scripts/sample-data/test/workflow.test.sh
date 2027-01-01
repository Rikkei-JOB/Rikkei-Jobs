#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
manage=../../.github/workflows/manage-sample-data.yml
tests=../../.github/workflows/test-sample-data.yml
grep -q '^  workflow_dispatch:' "$manage"
! grep -Eq 'push:|pull_request|workflow_call|upload-artifact' "$manage" || exit 1
grep -q 'id-token: write' "$manage"
grep -q 'default: true' "$manage"
grep -q 'github.ref == .*refs/heads/main' "$manage"
grep -q 'environment: ${{ inputs.env }}' "$manage"
grep -q 'bash scripts/sample-data/ops/send-samples.sh' "$manage"
! grep -Eq 'id-token|secrets\.|send-samples\.sh|ops/execute\.sh' "$tests" || exit 1
for test in host host-ec2 workflow; do grep -q "/$test.test.sh" "$tests"; done

temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
export temp
# Stub both external interfaces. No network, system SSH client or real keys.
cat > "$temp/mock.mjs" <<'EOF'
globalThis.fetch = async url => {
  if (!/^samples:ec2:72-1:[a-f0-9]{64}$/.test(url.searchParams.get('audience'))) throw Error();
  return Response.json({ value: 'fixture.proof.only' });
};
EOF
export NODE_OPTIONS="--import=$(node -p 'require("node:url").pathToFileURL(process.argv[1]).href' "$temp/mock.mjs")"
export GITHUB_REF=refs/heads/main GITHUB_EVENT_NAME=workflow_dispatch GITHUB_RUN_ATTEMPT=1
export GITHUB_SHA=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa SAMPLE_RELEASE_ID=72-1
export SAMPLE_INPUT='{"env":"ec2","action":"status","dry-run":true}'
export ACTIONS_ID_TOKEN_REQUEST_URL=https://example.invalid ACTIONS_ID_TOKEN_REQUEST_TOKEN=fixture
export SAMPLE_HOST=example.invalid SAMPLE_USER=tester
export SAMPLE_SSH_PRIVATE_KEY=fixture-key SAMPLE_SSH_KNOWN_HOSTS=fixture-host-key
ssh() {
  [[ ${!#} = samples && $* == *'tester@example.invalid samples' && $* == *StrictHostKeyChecking=yes* ]] || exit 8
  [[ $* != *fixture* && $* != *status* && $* != *ec2* ]] || exit 8
  [[ -z ${ACTIONS_ID_TOKEN_REQUEST_TOKEN:-} && -z ${SAMPLE_SSH_PRIVATE_KEY:-} ]] || exit 8
  cat > "$temp/payload"
  grep -q 'fixture.proof.only' "$temp/payload" || exit 8
  echo '{"exitCode":3,"phase":"verify","conflicts":[]}'
  return 3
}
export -f ssh
status=0
bash ops/send-samples.sh > "$temp/output" 2>&1 || status=$?
[[ $status = 3 ]]
grep -q '"phase":"verify"' "$temp/output"
! grep -q fixture "$temp/output" || exit 1
rm "$temp/payload"
for change in GITHUB_REF=refs/heads/test GITHUB_RUN_ATTEMPT=2 SAMPLE_RELEASE_ID=latest \
  'SAMPLE_INPUT={"action":"status","env":"ec2","actor":"other"}'; do
  if env "$change" bash ops/send-samples.sh > "$temp/output" 2>&1; then exit 1; fi
  [[ ! -f $temp/payload ]]
  ! grep -q fixture "$temp/output" || exit 1
done
if SSH_ORIGINAL_COMMAND='samples extra' bash ops/sample-ssh.sh; then exit 1; fi
echo "workflow checks passed"
