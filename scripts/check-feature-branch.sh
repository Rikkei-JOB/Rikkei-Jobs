#!/bin/sh

branch_pattern='^(feature|revert-[1-9][0-9]*-feature)/([A-Z]+-[0-9]+|[A-Z]+[0-9][A-Z0-9]*)-[a-z0-9]+(-[a-z0-9]+)*$'
branch=$1

if ! printf '%s\n' "$branch" | LC_ALL=C grep -Eq "$branch_pattern"; then
  printf 'Tên branch "%s" phải theo mẫu feature/<mã-task>-<tên> hoặc revert-<số-PR>-feature/<mã-task>-<tên>.\n' "$branch" >&2
  exit 1
fi
