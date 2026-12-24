#!/usr/bin/env sh
# NT-08: chạy bộ kiểm thử bảo mật xuyên suốt 7 module bằng một lệnh.
#   sh scripts/nt08/test-security.sh          # bộ chính và hồi quy (nt08, nt08-bug), phải xanh
#   sh scripts/nt08/test-security.sh bugs     # chỉ test tái hiện lỗi đã biết (tag nt08-bug)
# Cần JDK 21, Maven 3.9+ và Docker (recruitment-service chạy PostgreSQL bằng Testcontainers).
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
MODULES="api-gateway,libs/common-core,services/identity-service,services/profile-service,services/company-service,services/recruitment-service,services/assessment-service,services/learning-service,services/ai-service"

if [ "${1:-}" = "bugs" ]; then
    TAGS="nt08-bug"
    EXTRA="-DexcludedGroups=none"
else
    TAGS="nt08,nt08-bug"
    EXTRA=""
fi

cd "$ROOT/server"
# shellcheck disable=SC2086
mvn -pl "$MODULES" -am --fail-at-end package -Dgroups="$TAGS" -Dsurefire.failIfNoSpecifiedTests=false $EXTRA

echo
echo "Báo cáo chi tiết: server/<module>/target/surefire-reports/*Nt08*.txt"
