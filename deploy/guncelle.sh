#!/usr/bin/env bash
# Yeni sürümü yayına al: kodu çek, imajları yeniden derle, kapalı kalma süresi birkaç saniye.
# Veritabanı değişiklikleri (Flyway) backend açılırken kendiliğinden uygulanır. Önce yedek alınır.
set -euo pipefail
cd "$(dirname "$0")"
./yedekle.sh
git -C .. pull --ff-only
git -C "${WEB_DIR:-../../hadibakima-web}" pull --ff-only
docker compose up -d --build
docker image prune -f
docker compose ps
