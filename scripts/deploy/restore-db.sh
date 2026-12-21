#!/usr/bin/env sh
# NT-09: khôi phục một file sao lưu (.dump của backup-db.sh) vào một DB TRỐNG.
#   sh scripts/deploy/restore-db.sh /var/backups/rikkei-jobs/rikkei_jobs-20261210-023000.dump            # vào rikkei_jobs_restore
#   sh scripts/deploy/restore-db.sh <file.dump> rikkei_jobs_test                                         # tên DB khác
# DB đích phải chưa tồn tại: script tự tạo, không bao giờ ghi đè DB đang có dữ liệu.
# Khôi phục đè DB thật (sự cố) xem docs/deploy.md mục "Khôi phục khi mất dữ liệu".
set -eu

if [ $# -lt 1 ]; then
    echo "Cách dùng: $0 <file.dump> [tên-db-đích]" >&2
    exit 2
fi
DUMP=$1
TARGET=${2:-rikkei_jobs_restore}
PG_CONTAINER=${PG_CONTAINER:-rikkei-postgres}
POSTGRES_USER=${POSTGRES_USER:-postgres}

case "$TARGET" in
    *[!a-z0-9_]*|'') echo "Tên DB chỉ gồm a-z, 0-9, _" >&2; exit 2 ;;
esac
if [ ! -s "$DUMP" ]; then
    echo "Không thấy file sao lưu: $DUMP" >&2
    exit 2
fi

psql_q() {
    docker exec "$PG_CONTAINER" psql -U "$POSTGRES_USER" -d "$1" -v ON_ERROR_STOP=1 -tA -c "$2"
}

exists=$(psql_q postgres "SELECT 1 FROM pg_database WHERE datname = '$TARGET'")
if [ "$exists" = "1" ]; then
    echo "DB $TARGET đã tồn tại. Chọn tên khác, hoặc xoá trước: docker exec $PG_CONTAINER dropdb -U $POSTGRES_USER $TARGET" >&2
    exit 1
fi

echo "$(date '+%F %T') Tạo DB trống $TARGET"
docker exec "$PG_CONTAINER" createdb -U "$POSTGRES_USER" "$TARGET"

echo "$(date '+%F %T') Khôi phục $DUMP vào $TARGET"
docker exec -i "$PG_CONTAINER" pg_restore -U "$POSTGRES_USER" -d "$TARGET" --no-owner --no-privileges --exit-on-error < "$DUMP"

echo "$(date '+%F %T') Xong. Số dòng một số bảng chính:"
for table in public.users profile.candidate_profiles company.jobs recruitment.applications audit.audit_logs; do
    if [ "$(psql_q "$TARGET" "SELECT to_regclass('$table') IS NOT NULL")" = "t" ]; then
        printf '  %-32s %s\n' "$table" "$(psql_q "$TARGET" "SELECT count(*) FROM $table")"
    else
        printf '  %-32s %s\n' "$table" "(chưa có bảng)"
    fi
done
echo "Danh sách schema:"
psql_q "$TARGET" "SELECT nspname FROM pg_namespace WHERE nspname NOT LIKE 'pg_%' AND nspname <> 'information_schema' ORDER BY 1"
