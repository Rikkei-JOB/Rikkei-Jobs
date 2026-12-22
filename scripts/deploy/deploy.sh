#!/usr/bin/env sh
# NT-09: dựng hoặc cập nhật toàn bộ hệ thống trên server (chạy ở thư mục gốc repo trên server).
#   sh scripts/deploy/deploy.sh             # build và chạy theo code hiện tại
#   sh scripts/deploy/deploy.sh --pull      # git pull trước khi build
# Build từng image một để máy ít RAM không bị quá tải (Compose mặc định build song song).
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
cd "$ROOT"

if [ ! -f .env.production ]; then
    echo "Thiếu .env.production. Tạo từ mẫu: cp .env.production.example .env.production rồi điền khoá." >&2
    exit 1
fi

COMPOSE="docker compose -f compose.yaml -f compose.prod.yaml --env-file .env.production"

if [ "${1:-}" = "--pull" ]; then
    git pull --ff-only
fi

# Kiểm cấu hình (thiếu biến bắt buộc thì dừng ở đây).
$COMPOSE config --quiet

for service in mock identity-service profile-service company-service recruitment-service learning-service \
    internship-service assessment-service ai-service api-gateway web; do
    echo "==> Build $service"
    $COMPOSE build "$service"
done

echo "==> Khởi động"
$COMPOSE up -d --wait --wait-timeout 900
$COMPOSE ps
echo
echo "Xong. Mở https://$(grep -E '^DOMAIN=' .env.production | cut -d= -f2-)"
