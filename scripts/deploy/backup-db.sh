#!/usr/bin/env sh
# NT-09: sao lưu toàn bộ DB rikkei_jobs (mọi schema) ra file .dump (định dạng custom của pg_dump, đã nén),
# giữ BACKUP_KEEP bản mới nhất (mặc định 7). Chạy hằng ngày bằng cron, xem scripts/deploy/install-cron.sh.
#   sh scripts/deploy/backup-db.sh
# Biến (đọc từ môi trường hoặc .env.production ở thư mục gốc repo):
#   BACKUP_DIR (mặc định /var/backups/rikkei-jobs), BACKUP_KEEP (7), PG_CONTAINER (rikkei-postgres),
#   POSTGRES_USER (postgres), POSTGRES_DB (rikkei_jobs)
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
if [ -f "$ROOT/.env.production" ]; then
    # Chỉ lấy các biến cần cho sao lưu, không nạp cả file vào shell.
    for name in BACKUP_DIR BACKUP_KEEP PG_CONTAINER POSTGRES_USER POSTGRES_DB; do
        value=$(grep -E "^${name}=" "$ROOT/.env.production" | tail -n 1 | cut -d= -f2- || true)
        if [ -n "$value" ] && [ -z "$(eval "printf '%s' \"\${$name:-}\"")" ]; then
            export "$name=$value"
        fi
    done
fi

BACKUP_DIR=${BACKUP_DIR:-/var/backups/rikkei-jobs}
BACKUP_KEEP=${BACKUP_KEEP:-7}
PG_CONTAINER=${PG_CONTAINER:-rikkei-postgres}
POSTGRES_USER=${POSTGRES_USER:-postgres}
POSTGRES_DB=${POSTGRES_DB:-rikkei_jobs}

case "$BACKUP_KEEP" in
    ''|*[!0-9]*|0) echo "BACKUP_KEEP phải là số nguyên dương" >&2; exit 2 ;;
esac

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

# Không cho hai lần sao lưu chạy chồng nhau (cron và chạy tay cùng lúc).
exec 9>"$BACKUP_DIR/.backup.lock"
if command -v flock >/dev/null 2>&1 && ! flock -n 9; then
    echo "$(date '+%F %T') Đang có một lần sao lưu khác chạy, bỏ qua." >&2
    exit 1
fi

stamp=$(date '+%Y%m%d-%H%M%S')
file="$BACKUP_DIR/${POSTGRES_DB}-${stamp}.dump"
tmp="$file.partial"

echo "$(date '+%F %T') Bắt đầu sao lưu $POSTGRES_DB từ container $PG_CONTAINER"
umask 077
if ! docker exec "$PG_CONTAINER" pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc --no-owner --no-privileges > "$tmp"; then
    rm -f "$tmp"
    echo "$(date '+%F %T') LỖI: pg_dump thất bại" >&2
    exit 1
fi

# Kiểm file đọc được trước khi coi là bản sao lưu hợp lệ.
if ! docker exec -i "$PG_CONTAINER" pg_restore --list < "$tmp" > /dev/null; then
    rm -f "$tmp"
    echo "$(date '+%F %T') LỖI: file sao lưu hỏng (pg_restore --list thất bại)" >&2
    exit 1
fi
mv "$tmp" "$file"
size=$(du -h "$file" | cut -f1)
echo "$(date '+%F %T') Xong: $file ($size)"

# Giữ BACKUP_KEEP bản mới nhất, xoá các bản cũ hơn.
ls -1t "$BACKUP_DIR"/"${POSTGRES_DB}"-*.dump 2>/dev/null | tail -n +"$((BACKUP_KEEP + 1))" | while IFS= read -r old; do
    rm -f -- "$old"
    echo "$(date '+%F %T') Đã xoá bản cũ: $old"
done
echo "$(date '+%F %T') Hiện có $(ls -1 "$BACKUP_DIR"/"${POSTGRES_DB}"-*.dump | wc -l | tr -d ' ') bản trong $BACKUP_DIR"
