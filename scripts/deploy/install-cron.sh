#!/usr/bin/env sh
# NT-09: cài lịch sao lưu DB hằng ngày (mặc định 02:30 giờ máy) vào crontab của người dùng hiện tại.
#   sh scripts/deploy/install-cron.sh            # 02:30 mỗi ngày
#   BACKUP_CRON="0 3 * * *" sh scripts/deploy/install-cron.sh
# Chạy lại nhiều lần không tạo dòng trùng. Người dùng phải chạy được `docker` (thuộc nhóm docker).
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
SCHEDULE=${BACKUP_CRON:-30 2 * * *}
LOG=${BACKUP_LOG:-$HOME/rikkei-backup.log}
MARK="# rikkei-jobs-backup"
LINE="$SCHEDULE cd $ROOT && /bin/sh scripts/deploy/backup-db.sh >> $LOG 2>&1 $MARK"

current=$(crontab -l 2>/dev/null || true)
printf '%s\n' "$current" | grep -v "$MARK" | sed '/^$/d' > /tmp/rikkei-cron.$$ || true
printf '%s\n' "$LINE" >> /tmp/rikkei-cron.$$
crontab /tmp/rikkei-cron.$$
rm -f /tmp/rikkei-cron.$$

echo "Đã cài lịch sao lưu:"
crontab -l | grep "$MARK"
echo "Nhật ký: $LOG. Múi giờ cron theo máy: $(date +%Z)."
