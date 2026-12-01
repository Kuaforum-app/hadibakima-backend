#!/usr/bin/env bash
# Yönetici iki adımlı doğrulamasını (TOTP) açar.
# - Rastgele Base32 anahtar üretir, .env dosyasına ADMIN_TOTP_SECRET olarak yazar (ekrana YAZMAZ).
# - Google Authenticator / Microsoft Authenticator ile okutulacak QR kodu ~/totp-qr.png dosyasına koyar.
# - Backend'i yeniden başlatır. QR okutulduktan sonra dosyayı silin: rm ~/totp-qr.png
# ÖNCE web /yonetim giriş ekranında "doğrulama kodu" alanı canlıda olmalı; yoksa yönetici giremez.
# Geri almak için: .env içindeki ADMIN_TOTP_SECRET satırını silip `docker compose up -d backend`.
set -euo pipefail
cd "$(dirname "$0")"

if grep -q '^ADMIN_TOTP_SECRET=.\+' .env 2>/dev/null && [ "${1:-}" != "--yenile" ]; then
  echo "ADMIN_TOTP_SECRET zaten var. Yeni anahtar için: ./totp-kur.sh --yenile" >&2
  exit 1
fi
command -v qrencode >/dev/null 2>&1 || sudo apt-get install -y qrencode >/dev/null

SECRET=$(head -c 20 /dev/urandom | base32 | tr -d '=')
ADMIN=$(grep '^ADMIN_EMAIL=' .env | cut -d= -f2 | cut -d, -f1)
cp .env ".env.yedek-totp-$(date +%Y%m%d%H%M)"
sed -i '/^ADMIN_TOTP_SECRET=/d' .env
echo "ADMIN_TOTP_SECRET=$SECRET" >> .env

qrencode -o ~/totp-qr.png -s 8 "otpauth://totp/HadiBakima:${ADMIN}?secret=${SECRET}&issuer=HadiBakima&digits=6&period=30"
chmod 600 ~/totp-qr.png
unset SECRET
docker compose up -d backend >/dev/null
echo "Tamam: anahtar .env'e yazıldı, QR ~/totp-qr.png, backend yeniden başlatıldı."
