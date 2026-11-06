# Güvenlik denetimi — Berberim (2026-11-05)

Kapsam: `D:\berber-randevu-sistemi-BACKEND`, `D:\berberim-web`, `D:\berberimapp`.
Yöntem: kod okuması + canlı test (curl/psql) + OSV veritabanı sorgusu + npm audit.
Bu rapordaki her "DÜZELTİLDİ" satırı gerçek komut çıktısıyla doğrulanmıştır.

## Özet

| Alan | Önce | Sonra |
|---|---|---|
| Java bağımlılık CVE kaydı | 75 | 2 (ikisi de uygulanamaz) |
| Davet kodu saklama | düz metin | AES-256-GCM + HMAC-SHA256 |
| Doğrulama kodu özeti | tuzsuz SHA-256 (kırılabilir) | HMAC-SHA256 |
| Yükleme MIME kontrolü | uzantı + istemci başlığı | gerçek sihirli baytlar |
| Güvenlik başlıkları | yalnız Caddy | uygulama + Caddy |

## 1. Bağımlılık CVE'leri (en ciddi bulgu)

Spring Boot 3.4.4 (Nisan 2025) → **3.5.16**. Ayrıca kalan nokta sürümler sabitlendi:
`tomcat.version=10.1.59`, `jackson-bom.version=2.21.7`, `postgresql.version=42.7.12`.

OSV sorgusuyla doğrulanan, düzeltilen başlıca kayıtlar:

| Kütüphane | Sürüm | CVE | Konu |
|---|---|---|---|
| spring-security-core | 6.4.4 | CVE-2025-41248 | anotasyon tespiti ile yetki atlama |
| spring-security-core | 6.4.4 | CVE-2025-41232 | private metotta @PreAuthorize atlama |
| spring-security-core | 6.4.4 | CVE-2025-22234 | DaoAuthenticationProvider zamanlama saldırısı |
| spring-webmvc | 6.2.5 | CVE-2025-41242 | Path Traversal |
| spring-webmvc | 6.2.5 | CVE-2026-41853 | Multipart istek kaçakçılığı |
| spring-webmvc | 6.2.5 | CVE-2026-41843/41844 | Path Traversal (versiyonlu statik) / Open Redirect |
| tomcat-embed-core | 10.1.39 | CVE-2025-31650/31651 | HTTP/2 öncelik başlığı DoS / Rewrite bypass |
| tomcat-embed-core | 10.1.39 | CVE-2025-48988 | Multipart yüklemede DoS |
| tomcat-embed-core | 10.1.39 | CVE-2026-42498 | WebSocket kimlik başlığı sızması |
| jackson-databind | 2.18.3 | CVE-2026-54512/54514 | polimorfik tip atlama / SSRF |
| jackson-databind | 2.18.3 | CVE-2026-91776/91777 | tip kimliği bellekte tutma / karesel DoS |
| postgresql (pgjdbc) | 42.7.5 | CVE-2025-49146 | channelBinding zorunluyken güvensiz geri düşme |
| postgresql (pgjdbc) | 42.7.5 | CVE-2026-42198/54291 | SCRAM CPU tüketimi / sessiz kimlik düşüşü |

Kalan 2 kayıt **uygulanamaz** (yalnız Spring 7.0.9'da düzeltilmiş, kod bunları kullanmıyor):
- CVE-2026-47890 — SSE akışı; kodda `SseEmitter`/`text/event-stream` yok (0 eşleşme).
- CVE-2026-47884 — XsltView; kodda XSLT yok (0 eşleşme).

Doğrulama: `mvn test` 33/33, duman testi 20/20, çözülen jar sürümleri
`jackson-databind-2.21.7.jar`, `tomcat-embed-core-10.1.59.jar`, `postgresql-42.7.12.jar`.

## 2. Davet kodu: düz metin → şifreli + HMAC

V5 migration `code` kolonunu kaldırdı; yerine `code_hash` (arama) + `code_enc` (gösterim) geldi.

**Kendi bulduğum hata ve düzeltmesi:** ilk sürümde hash tuzsuz SHA-256'ydı. 31^6 ≈ 887 milyon
olasılık olduğu için veritabanı yedeğini alan biri tüm adayları hesaplayıp kodu bulabilirdi —
şifreleme anlamsız kalırdı. Artık `CodeHasher` HMAC-SHA256 kullanıyor; anahtar uygulamada
(`app.invite-key`, boşsa `jwt.secret`), veritabanında değil.

Aynı zaaf 6 haneli e-posta kodlarında da vardı (1.000.000 olasılık, tuzsuz SHA-256):
`AccountCodeService` de `CodeHasher`'a geçirildi.

Doğrulama: üretilen kod `SU**G`; DB'deki özet tuzsuz SHA-256'ya **eşit değil**; önizleme HTTP 200.
E-posta doğrulama akışı `PlatformFlowTest` içinde uçtan uca geçiyor.

## 3. Yükleme güvenliği

- `MediaTypeSniffer`: tür ilk 32 bayttan okunur (jpg/png/webp/heic/mp4/mov/webm).
  Uzantı ile içerik uyuşmazsa 400. Dosya adı içerikten türetilen uzantıyla yazılır.
- `UploadHeadersFilter`: `nosniff`, `CSP default-src 'none'; sandbox`, `CORP`, `immutable`.
- `SecurityHeadersFilter` (yeni): tüm yanıtlara `nosniff`, `X-Frame-Options: DENY`,
  `Referrer-Policy`, `Permissions-Policy`, `COOP`.
- Boyut sınırı 10 MB (foto), multipart toplam 110 MB; `MaxUploadSizeExceededException` → 413.

Doğrulama: HTML içerikli sahte jpg → 400; gerçek PNG → 200 + başlıklar yerinde.

## 4. Temiz çıkan alanlar (kod okumasıyla doğrulandı)

- **Yetkilendirme / IDOR**: servis, çalışan, randevu, davet sorguları `findByIdAndBusinessId`
  ile işletmeye bağlı. `SecurityConfig` `anyRequest().denyAll()` ile kapanıyor.
- **JWT**: HS256 + doğrulama; her istekte kullanıcı DB'den yükleniyor, `isEnabled` (ban) ve
  `tokensValidAfter` (şifre değişince eski token iptali) kontrol ediliyor.
- **SQL enjeksiyonu**: `JdbcTemplate` kullanılan yerlerde tablo adları sabit liste, değerler
  parametreli (`?`). Kullanıcı girdisi SQL'e eklenmiyor.
- **XSS (sunucu tarafı)**: `SharePreviewController.esc` `& < > " '` kaçışı yapıyor.
  Web'de `dangerouslySetInnerHTML` / `innerHTML` / `eval` yok (0 eşleşme).
- **Hesap sızdırma**: `forgot-password` var olmayan e-postada sessiz geçiyor; giriş hatası
  tek mesaj ("E-posta veya şifre hatalı").
- **Hız sınırı**: login, kayıt, davet önizleme, şifre sıfırlama, kod doğrulama, randevu,
  iptal ve public okuma için ayrı kovalar; 429 + `Retry-After`.
- **Sırlar**: üç repoda özel anahtar/AWS/GitHub token deseni yok; `.env` hiç commit edilmemiş;
  `application.properties` tüm gizli değerleri ortam değişkeninden okuyor.
- **Canlı açılış koruması**: `StartupSafetyCheck` geliştirme JWT anahtarı veya zayıf admin
  şifresiyle açılışı reddediyor.
- **Actuator yok**; hata yakalayıcı iç hatayı loglayıp istemciye genel mesaj dönüyor.
- **Sağlık ucu** yalnız `{"status":"UP"}` döndürüyor.
- **WebSocket**: `/api/panel/ws` `ROLE_STAFF` gerektiriyor; olaylar `businessId` ile filtreleniyor
  (kiracılar arası sızıntı yok); oturum başına 64 KB / 5 sn yazma sınırı var.
- **npm audit**: web 0 açık. Mobil 9 orta (hepsi `glob`/`minimatch` DoS, derleme araçlarında;
  düzeltmek expo 53'e düşürmek demek → kabul edildi, çalışma zamanı etkisi yok).

## 5. Açık kalanlar (bilinçli olarak dokunulmadı)

1. **Caddy'de CSP yok.** PWA için CSP eklenmeli ama doğrulanmadan canlıya alınırsa sayfayı
   kırabilir; sunucuda denenerek eklenmeli. Diğer başlıklar Caddy'de mevcut.
2. **Token yenileme yok** (30 günlük access token). Çalınan token 30 gün geçerli; refresh token
   + kısa access token ayrı bir iş.
3. **`application-dev.properties` git'te** ve geliştirme sırları içeriyor (dosyanın kendisinde
   "canlıda kullanma" uyarısı var, `StartupSafetyCheck` canlıda engelliyor). Risk kabul edildi.
4. **`google-services.json` git'te** (Firebase API anahtarı). Firebase anahtarı sır değildir ama
   Google Cloud'da paket adı + SHA-1 kısıtı verilmiş olmalı — kontrol edilmeli.
5. **SMS günlüğü tam telefon numarası yazıyor** (`ConfiguredSmsGateway`). KVKK açısından
   maskelenmesi iyi olur.
6. **Hız sınırı bellekte**; çok sunuculu kurulumda Redis'e taşınmalı (kod bunu not ediyor).
   `server.forward-headers-strategy=native` yalnız vekil arkasında güvenli — compose backend'i
   dışarı açmıyor (`expose`, `ports` değil), bu doğru.
7. **Abonelik bitince panel kapanmıyor**, yalnız yeni randevu alımı kapanıyor. Ürün kararı.
8. **`eas.json` production hâlâ `https://ALANADI`** — `app.config.js` bunu görüp derlemeyi
   durduruyor (sessiz hata yok), ama yayın öncesi doldurulmalı.

## 6. Doğrulama komutları (tekrar çalıştırılabilir)

```
mvn -o test                     # 33/33
node tools/smoke.mjs            # 20/20
npx tsc --noEmit (berberim-web) # 0 hata
npm audit --omit=dev            # web: 0
```
