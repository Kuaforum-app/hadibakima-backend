#!/usr/bin/env bash
# Veritabanı ve yüklenen dosyaların yedeği. Her gece çalışması için (crontab -e):
#   15 4 * * * /home/KULLANICI/berber-randevu-sistemi-BACKEND/deploy/yedekle.sh >> /var/log/berberim-yedek.log 2>&1
# Yedekler deploy/yedekler klasöründe tutulur, 14 günden eskiler silinir.
# ÖNEMLİ: Yedeklerin bir kopyasını sunucu DIŞINA da alın (örn. rclone ile bulut depolama), sunucu çökerse işe yarasın.
set -euo pipefail
cd "$(dirname "$0")"
set -a; . ./.env; set +a

STAMP=$(date +%Y%m%d-%H%M)
mkdir -p yedekler

docker compose exec -T db sh -c 'exec mysqldump --single-transaction --routines --no-tablespaces -uroot -p"$MYSQL_ROOT_PASSWORD" "$MYSQL_DATABASE"' \
  | gzip > "yedekler/db-$STAMP.sql.gz"

docker run --rm -v berberim_uploads:/u:ro -v "$PWD/yedekler:/b" alpine \
  tar czf "/b/uploads-$STAMP.tgz" -C /u .

find yedekler -type f -mtime +14 -delete

# Sunucu dışına kopya: .env içinde RCLONE_REMOTE verildiyse (ör. "yedek:berberim") rclone ile gönderilir.
# Kurulum: sudo apt install rclone && rclone config  (KURULUM.md > 9. Yedek)
if [ -n "${RCLONE_REMOTE:-}" ]; then
  if command -v rclone >/dev/null 2>&1; then
    rclone copy "yedekler/db-$STAMP.sql.gz" "$RCLONE_REMOTE/"
    rclone copy "yedekler/uploads-$STAMP.tgz" "$RCLONE_REMOTE/"
    rclone delete --min-age 30d "$RCLONE_REMOTE/" || true
    echo "$(date '+%F %T') dışarı kopya tamam: $RCLONE_REMOTE"
  else
    echo "UYARI: RCLONE_REMOTE verildi ama rclone kurulu değil; dışarı kopya alınmadı" >&2
  fi
fi
echo "$(date '+%F %T') yedek tamam: db-$STAMP.sql.gz, uploads-$STAMP.tgz"
