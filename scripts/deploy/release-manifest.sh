#!/usr/bin/env bash
set -euo pipefail

directory=$(cd -- "$(dirname -- "$0")" && pwd)
services="$directory/release-services.json"
repository=rikkei-job/rikkei-jobs

validate() {
    jq -e --slurpfile catalog "$services" --arg repository "$repository" '
        def positive_integer: type == "number" and . > 0 and floor == .;
        . as $release
        | .schema_version == 1
          and .repository == $repository
          and (.git_sha | test("^[a-f0-9]{40}$"))
          and (.ci_run_id | positive_integer)
          and (.ci_run_attempt | positive_integer)
          and (.platform == "linux/amd64" or .platform == "linux/arm64")
          and ((.images | keys) == ($catalog[0] | map(.service) | sort))
          and all($catalog[0][].service;
              . as $service
              | ($release.images[$service] | test(
                "^ghcr[.]io/" + $repository + "-" + $service + "@sha256:[a-f0-9]{64}$")))
    ' "$@" >/dev/null
}

case "${1:-}" in
    validate)
        validate "${2:?Expected manifest path}"
        ;;
    assemble)
        fragments=("${2:?Expected digest directory}"/*.json)
        release=$(jq -s -e --slurpfile catalog "$services" '
            def identity: {repository, git_sha, ci_run_id, ci_run_attempt, platform};
            (.[0] | identity) as $identity
            | if (map(.service) | sort) != ($catalog[0] | map(.service) | sort)
                or (all(.[]; identity == $identity) | not)
              then error("Digest fragments must cover each service once, for one build attempt")
              else $identity + {schema_version: 1, images: (map({key: .service, value: .image}) | from_entries)}
              end
        ' "${fragments[@]}")
        validate <<< "$release"
        printf '%s\n' "$release"
        ;;
    *)
        echo 'Usage: release-manifest.sh validate FILE | assemble DIGEST_DIR' >&2
        exit 2
        ;;
esac
