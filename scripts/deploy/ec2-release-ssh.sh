#!/usr/bin/env bash
set -euo pipefail

case "${SSH_ORIGINAL_COMMAND:-}" in
    status) exec sudo -n /opt/rikkei-release/ec2-release.sh status ;;
    apply) exec sudo -n /opt/rikkei-release/ec2-release.sh apply ;;
    *) echo 'Only status and apply are available to GitHub Actions.' >&2; exit 2 ;;
esac
