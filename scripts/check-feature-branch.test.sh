#!/bin/sh
set -eu

check='scripts/check-feature-branch.sh'

for branch in feature/UT-04-job-kanban revert-50-feature/UT-04-job-kanban; do
  if ! sh "$check" "$branch"; then
    printf 'Expected accepted branch: %s\n' "$branch" >&2
    exit 1
  fi
done

for branch in revert-foo-feature/UT-04-job-kanban revert-50-feature/ut-04-job-kanban feature/ut-04-job-kanban; do
  if sh "$check" "$branch" >/dev/null 2>&1; then
    printf 'Expected rejected branch: %s\n' "$branch" >&2
    exit 1
  fi
done
