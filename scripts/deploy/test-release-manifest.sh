#!/usr/bin/env bash
set -euo pipefail

directory=$(cd -- "$(dirname -- "$0")" && pwd)
temp=$(mktemp -d)
trap 'rm -rf -- "$temp"' EXIT
mkdir "$temp/fragments"
sha=$(printf '%040d' 1)
digest=$(printf '%064d' 1)

while read -r service; do
    jq -n --arg service "$service" --arg git_sha "$sha" --arg digest "$digest" '
        {service: $service, repository: "rikkei-job/rikkei-jobs", git_sha: $git_sha,
         ci_run_id: 1, ci_run_attempt: 1, platform: "linux/amd64",
         image: ("ghcr.io/rikkei-job/rikkei-jobs-" + $service + "@sha256:" + $digest)}
    ' > "$temp/fragments/$service.json"
done < <(jq -r '.[].service' "$directory/release-services.json")

bash "$directory/release-manifest.sh" assemble "$temp/fragments" > "$temp/release.json"
bash "$directory/release-manifest.sh" validate "$temp/release.json"
jq -e '.images | length == 11' "$temp/release.json" >/dev/null

reject() {
    if bash "$directory/release-manifest.sh" "$@" >/dev/null 2>&1; then
        printf 'Expected rejection: %s\n' "$*" >&2
        exit 1
    fi
}

for expression in 'del(.images.web)' '.images.redis = .images.web'     '.images.web = (.images.web | sub("rikkei-job"; "wrong"))'     '.images.web = (.images.mock)' '.images.web = (.images.web + "x")'; do
    jq "$expression" "$temp/release.json" > "$temp/invalid.json"
    reject validate "$temp/invalid.json"
done
cp "$temp/fragments/web.json" "$temp/fragments/duplicate.json"
reject assemble "$temp/fragments"
rm "$temp/fragments/duplicate.json"
jq '.ci_run_attempt = 2' "$temp/fragments/web.json" > "$temp/web.json"
mv "$temp/web.json" "$temp/fragments/web.json"
reject assemble "$temp/fragments"
echo 'Release manifest checks passed.'
