# HadiBakıma — canlıya alma rehberi

Tek sunucu, tek alan adı. Sunucuda üç parça çalışır (Docker Compose):

```
İnternet ──443──▶ Caddy (HTTPS sertifikası + PWA dosyaları)
                    ├── /api/*, /uploads/*  ─▶ backend (Spring Boot, 8080)  ─▶ PostgreSQL 17
                    ├── /b/* (WhatsApp/Instagram botları) ─▶ backend link önizlemesi
                    └── diğer her şey ─▶ PWA (müşteri sayfası)
```

Mobil uygulama da aynı adrese (`https://ALANADI`) bağlanır.

---

## 0. Önce bilgisayarında

1. `mvnw clean test` → hepsi geçmeli.
2. `tools\dogrula.bat` → PostgreSQL ile açılıp duman testi geçmeli.
3. Kod bir git deposundaysa (GitHub/GitLab, **özel/private** depo) sunucuya `git clone` ile çekmek en kolayı. Değilse iki klasörü (backend ve `berberim-web`) WinSCP ile sunucuya kopyalayabilirsin (`target`, `node_modules`, `uploads` klasörlerini kopyalama).

## 1. Alan adı

- QR kodlar bu adresi gösterecek ve **basılı QR'lar sonradan değiştirilemez**. Kısa, yazması kolay, uzun vadede kullanacağın bir ad seç.
- `.com` ya da `.com.tr` olabilir. Alan adını aldığın firmanın DNS panelinden 2. adımda kayıt ekleyeceksin.

## 2. Sunucu (VPS)

- **Ubuntu 24.04 LTS**, en az **2 vCPU / 4 GB RAM / 40 GB disk** (Java + PostgreSQL birlikte; 2 GB RAM sıkışık olur).
- **Konum ve KVKK:** Sunucu Türkiye'deyse müşteri verisinin saklanması yurt dışına aktarım sayılmaz. Yurt dışında bir sunucu (örn. Almanya) seçersen bu, KVKK m.9 kapsamında yurt dışı aktarımdır: sağlayıcıyla standart sözleşme imzalanması ve 5 iş günü içinde Kurum'a bildirilmesi gerekir. Kararı avukatınla birlikte ver; seçtiğin ülkeyi `.env`'de `LEGAL_HOSTING_COUNTRY` olarak yaz (gizlilik metni buna göre değişir).
- DNS panelinde iki **A kaydı** ekle (değer: sunucunun IP adresi):
  - `@` → `SUNUCU_IP`
  - `www` → `SUNUCU_IP`

## 3. Sunucuyu hazırla

```bash
ssh root@SUNUCU_IP
apt update && apt -y upgrade
adduser hadibakima && usermod -aG sudo hadibakima
# Güvenlik duvarı: sadece SSH ve web
ufw allow OpenSSH && ufw allow 80 && ufw allow 443 && ufw --force enable
# Docker
curl -fsSL https://get.docker.com | sh
usermod -aG docker hadibakima
exit
ssh hadibakima@SUNUCU_IP
```

## 4. Kodu getir

```bash
cd ~
git clone <backend-deposu> berber-randevu-sistemi-BACKEND
git clone <pwa-deposu> berberim-web
cd berber-randevu-sistemi-BACKEND/deploy
```

(İki klasör yan yana olmalı; değilse `.env`'de `WEB_DIR` ile PWA klasörünü göster.)

## 5. E-posta (SMTP)

Doğrulama ve şifre sıfırlama kodları için bir SMTP sağlayıcısı gerekir (Brevo, Mailgun, Amazon SES, Yandex 360 vb.).

1. Sağlayıcıda hesap aç, **alan adını doğrula**. Sağlayıcının verdiği **SPF, DKIM** (ve önerilen **DMARC**) kayıtlarını DNS'e ekle. Bunlar olmadan e-postalar istenmeyen kutusuna düşer.
2. SMTP sunucusu, port (genelde 587), kullanıcı adı ve şifreyi `.env`'e yaz. `MAIL_FROM` alan adından bir adres olsun (örn. `bildirim@ALANADI`).

## 5b. SMS (müşteriye onay, ret ve hatırlatma)

1. Netgsm'de hesap aç, bir **gönderici adı (SMS başlığı)** başvurusu yap (örn. `HADIBAKIMA`); onaylanması birkaç gün sürebilir.
2. Netgsm panelinde bir **API kullanıcısı** oluştur, gerekiyorsa sunucunun IP adresini API erişimine ekle.
3. `.env`: `SMS_PROVIDER=netgsm`, `SMS_USERNAME`, `SMS_PASSWORD`, `SMS_HEADER`.

Mesajlar bilgilendirme amaçlıdır (randevu onayı, ret, iptal, saat değişikliği, 3 saat önce hatırlatma); kampanya/reklam eklenmez, bu yüzden İYS izni gerekmez. Sadece online istek gönderen müşterilere gider (elle eklenen randevulara gitmez). Her işletmenin SMS'i yönetici panelinden ayrı ayrı açılıp kapatılabilir. SMS ücretli olduğu için Netgsm bakiyesini takip et.

## 6. Ayarlar (`.env`)

```bash
cp .env.example .env
nano .env
```

Rastgele değerleri üret ve yapıştır:

```bash
openssl rand -base64 48   # JWT_SECRET
openssl rand -base64 24   # DB_PASSWORD
openssl rand -base64 24   # DB_PASSWORD
```

- `ADMIN_PASSWORD` en az 12 karakter.
- `LEGAL_*` alanlarına şirket/şahıs bilgilerini yaz (gizlilik ve kullanım koşulları sayfalarında görünür).
- `.env` dosyasını kimseyle paylaşma, git'e ekleme. `chmod 600 .env`.

## 7. Başlat

```bash
docker compose up -d --build        # ilk derleme birkaç dakika sürer
docker compose ps                   # üçü de "running" olmalı
docker compose logs -f backend      # "Started BerberRandevuSistemiApplication" görünmeli
```

Backend açılmazsa günlükte **"Güvensiz ayarlarla açılmıyor"** ve altında maddeler görürsün; `.env`'i düzeltip `docker compose up -d` yeterli.

Caddy yapılandırmasını kontrol etmek için:

```bash
docker compose exec web caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile
```

HTTPS sertifikası ilk istekte otomatik alınır. Alınamıyorsa: DNS kaydı doğru mu (`ping ALANADI`), 80/443 portları açık mı?

## 8. Kontrol listesi

- [ ] `https://ALANADI` açılıyor, kilit simgesi var.
- [ ] `https://ALANADI/gizlilik` sayfasında "Taslak" uyarısı **yok** (şirket bilgileri girildi).
- [ ] Mobil uygulamadan işletme kaydı → e-postaya doğrulama kodu geldi → kod girildi → `https://ALANADI/b/<kisa-ad>` açılıyor.
- [ ] Telefondan randevu isteği gönderildi, uygulamada göründü, onaylandı.
- [ ] Linki WhatsApp'ta kendine gönder: işletme adı ve fotoğrafıyla önizleme çıkmalı. (Facebook'un "Sharing Debugger" aracıyla da denenebilir.)
- [ ] Yönetici paneli `https://ALANADI/yonetim` açılıyor (`ADMIN_EMAIL` / `ADMIN_PASSWORD`).
- [ ] Bir isteği onaylayınca müşterinin telefonuna SMS geldi (SMS ayarlandıysa).
- [ ] Yedek alındı ve geri yüklemesi denendi (aşağıda).
- [ ] `https://ALANADI/api/public/health` → `{"status":"UP"}`. Bu adresi ücretsiz bir izleme servisine (UptimeRobot, Better Stack) 5 dakikada bir kontrol edecek şekilde ekle; site ya da veritabanı çökerse e-posta/SMS gelir.
- [ ] `https://ALANADI/robots.txt` ve `https://ALANADI/sitemap.xml` açılıyor; Google Search Console'a site eklenip sitemap gönderildi.

## 9. Yedek

```bash
chmod +x yedekle.sh guncelle.sh
./yedekle.sh                 # deploy/yedekler altına db-*.sql.gz ve uploads-*.tgz
crontab -e                   # her gece 04:15:
# 15 4 * * * /home/hadibakima/berber-randevu-sistemi-BACKEND/deploy/yedekle.sh >> /home/hadibakima/yedek.log 2>&1
```

**Yedeğin bir kopyası sunucu dışında olmalı** (sunucu bozulursa yedek de gider). `yedekle.sh` bunu `rclone` ile kendisi yapar:

```bash
sudo apt install rclone
rclone config            # bir bulut depolama tanımla (ör. adı "yedek"); Backblaze B2, Google Drive, S3 uyumlu…
nano .env                # RCLONE_REMOTE=yedek:hadibakima   satırını ekle
./yedekle.sh             # sonda "dışarı kopya tamam" yazmalı
```

Dışarıdaki kopyalar 30 gün tutulur. Yedeklerde müşteri verisi olduğu için gittiği yerin de KVKK açısından uygun olması gerekir (yurt dışındaysa aydınlatma metninde belirtilmeli).

Geri yükleme (deneme için):

```bash
gunzip -c yedekler/db-YYYYMMDD-HHMM.sql.gz | docker compose exec -T db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

## 10. Güncelleme

```bash
./guncelle.sh    # yedek alır, git pull, imajları yeniden derler, yeniden başlatır
```

Veritabanı değişiklikleri (`db/migration/V2__...sql` gibi yeni dosyalar) backend açılırken Flyway tarafından kendiliğinden uygulanır.

## 11. Mobil uygulama

Mağaza sürümü derlenirken adresler `eas.json` > `build` > `production` > `env` içinde verilir (`https://ALANADI` yazan yerlere gerçek adres). Verilmezse ya da https değilse `app.config.js` build'i bilerek durdurur:

```
EXPO_PUBLIC_API_URL=https://ALANADI
EXPO_PUBLIC_WEB_URL=https://ALANADI
```

Uygulama mağazaları gizlilik politikası adresi ister: `https://ALANADI/gizlilik`.

## 12. Hukuki kontrol (yayından önce)

Gizlilik/aydınlatma metni ve kullanım koşulları **taslaktır**; bir avukata ya da KVKK danışmanına kontrol ettir. Özellikle:

- İşletmeler müşteri verisinin **veri sorumlusu**, sen **veri işleyen**sin: işletmelerle bir veri işleme sözleşmesi (kullanım koşullarına ek) yapılması önerilir.
- Yurt dışına aktarım: anlık bildirim servisi (Expo/Google/Apple), e-posta sağlayıcısı ve (yurt dışındaysa) sunucu. Her biri için KVKK m.9'daki güvencenin (standart sözleşme + Kurum'a bildirim) nasıl sağlanacağı.
- VERBİS: çalışan sayısı ve bilanço eşiklerine göre kayıt yükümlülüğün olup olmadığı.
- Abonelik satışı için mesafeli satış / ön bilgilendirme metinleri ve fatura.
