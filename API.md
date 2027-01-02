# HadiBakıma — Backend API

Tek backend, çok işletme (multi-tenant SaaS). İşletmeler mobil uygulamayı indirip **kendileri kaydolur** (1 ay / 30 gün deneme), profillerini, fotoğraf ve videolarını yükler; ödeme gelince yönetici aboneliği 1 yıl uzatır. Müşteriler QR kod / link ile işletmenin profilini görür, beğenirse **hesap açmadan randevu isteği** gönderir; **berber süreyi belirleyip onaylar**.

```
Platform yöneticisi (sen)  ── /api/admin/**   işletmeleri gör, abonelik uzat/durdur
İşletme sahibi (OWNER)     ── /api/owner/**   işletme profili, QR, hizmetler, berberler, genel tablo
                           ── /api/panel/**   (sahip de berberdir) kendi takvimi
Berber (STAFF)             ── /api/panel/**   kendi takvimi, kendi profili, manuel randevu
Müşteri (PWA, girişsiz)    ── /api/public/**  profil, müsait saatler, randevu isteği, iptal
```

## Temel bilgiler

- **Kimlik doğrulama:** `POST /api/auth/login` → `accessToken`. Sonraki isteklerde `Authorization: Bearer <token>`. Token 30 gün geçerli.
- **Tarih/saat:** Türkiye saati, saat dilimi bilgisi olmadan. Tarih `2026-11-05`, tarih-saat `2026-11-05T14:30:00`, saat `14:30:00`.
- **Günler:** `1=Pazartesi … 7=Pazar`.
- **Para:** sayı olarak (`300.00`), TL.
- **Telefon:** her biçim kabul edilir (`0532 123 45 67`, `+90…`), `5321234567` olarak saklanır ve döner.
- **Hata biçimi (hepsi aynı):**
  ```json
  { "code": 409, "message": "Seçilen saat artık müsait değil, lütfen başka bir saat seçin" }
  { "code": 400, "message": "Ad soyad boş bırakılamaz", "fieldErrors": { "customerName": "Ad soyad boş bırakılamaz" } }
  ```
  `401` → oturum geçersiz/süresi dolmuş (Flutter: girişe yönlendir) · `403` → yetki yok veya abonelik bitmiş · `404` → bulunamadı · `409` → çakışma / zaten var.

### Randevu durumları

| Durum | Anlamı | Geçebileceği durumlar |
|---|---|---|
| `PENDING` | Müşterinin isteği. **Saati kapatmaz** (aynı saate birden fazla istek gelebilir) | `CONFIRMED` (sadece `/approve` ile), `REJECTED`, `CANCELED` |
| `CONFIRMED` | Berber süreyi belirleyip onayladı, saat dolu | `COMPLETED`, `CANCELED`, `NO_SHOW` |
| `COMPLETED` | Hizmet verildi, ciroya yansır | `NO_SHOW`, `CONFIRMED` (düzeltme) |
| `NO_SHOW` | Müşteri gelmedi | `COMPLETED`, `CONFIRMED` (düzeltme) |
| `REJECTED` | Berber isteği kabul etmedi (müşteri `rejectReason`'ı görür). Saati gelene kadar yanıtlanmayan istek de otomatik olarak bu duruma düşer: `rejectReason` = "İşletme isteğe zamanında yanıt veremedi" | — |
| `CANCELED` | Müşteri iptal etti / onaylı randevu iptal edildi | — |

### Şifre kuralları (`400`)
Kayıt, davetle katılma, şifre sıfırlama/değiştirme, sahibin çalışan şifresi ve yöneticinin işletme açması aynı kuralı uygular:
en az 8 karakter, **en az bir harf ve bir rakam**, yaygın şifre olmaz (`12345678`, `password1`, `sifre123`, `berber123`…),
aynı karakter art arda 4 kez olmaz (`aaaa`), 5'li sıralı dizi olmaz (`12345`, `abcde`). Hata mesajı nedeni söyler; `fieldErrors` alanında da gelir.
Uygulama ve PWA aynı kuralları yazarken gösterir (güç göstergesi).

### Telefon numaraları
Uygulama ve PWA numarayı ülke koduyla gönderir: `"+90 553 180 41 87"`. Müşteri telefonunu sunucu tek biçime çevirir:
Türkiye cep → `5531804187` (eski `0553…`, `553…`, `+90…` hepsi kabul), diğer ülkeler → `+4915123456789` (8-15 hane).
Müşteriye SMS gönderilmez; müşteri randevusunun durumunu yönetim linkinden (`/r/{token}`) takip eder.

### Hız sınırı (`429`)
IP başına: giriş 5 dakikada 10, kayıt saatte 5, şifre sıfırlama 15 dakikada 5, doğrulama kodu 15 dakikada 10, randevu isteği saatte 60, iptal/öneri yanıtı saatte 60, müşteri sayfası okuma dakikada 300, jeton yenileme (`/api/auth/refresh`) saatte 60, dosya yükleme (tüm yükleme uçları birlikte) saatte 60. İstemci 429'u oturum sonu saymamalı.

**Yanlış şifre kilidi (6 Ara, kademeli):** aynı e-posta + IP için 5 yanlış girişte kilit: 1. kilit **30 sn**, sonraki 5 yanlışta **2 dk**, sonra **5 dk**, sonra **15 dk** (orada kalır). Doğru giriş seviyeyi sıfırlar. Kilitliyken `POST /api/auth/login` → `429` + `Retry-After: <kalan saniye>` başlığı; mesaj 60 sn altında "N saniye sonra tekrar dene…", üstünde "N dakika sonra…". E-posta başına tüm IP'lerden 15 dk'da 30 yanlış → 15 dk kilit (aynen).

**Jeton süresi ve döndürme (G-03, 2 Aralık):** erişim jetonu (`accessToken`) **1 saat** (`expiresIn` = 3600000 ms), yenileme jetonu 90 gün. `POST /api/auth/refresh` `{ "refreshToken" }` → `/login` ile aynı yanıt ve **her seferinde YENİ `refreshToken`**; istemci yenisini HER ZAMAN kaydetmeli, eskisi bir kez kullanılmış sayılır. **5 Ara (V18):** kullanılmış jeton ilk kullanımdan sonraki **60 sn** içinde tekrar gelirse kabul edilir ve yeni jeton döner (telefon yeni jetonu kaydedemeden kapandıysa oturum düşmesin). 60 sn sonra aynı yenileme jetonu gelirse çalınmış sayılır, o cihazın zinciri tümden iptal edilir → `400` "Oturumunuz sonlandırılmış; tekrar giriş yapın". Aynı anda birden çok refresh atmayın (tek uçuş). Bu sürümden önce verilmiş (jti taşımayan) yenileme jetonları kabul edilmez → herkes bir kez yeniden giriş yapar. **Çıkış:** `POST /api/auth/logout` `{ "refreshToken" }` (giriş gerekmez) → `204`, o cihazın zinciri sunucuda iptal edilir; jeton bozuk/eskiyse de `204`. Ayrıca işletme başına saatte en fazla 30 randevu isteği (`app.max-requests-per-business-hour`); aşılırsa `429` "Bu işletme şu anda çok fazla randevu isteği alıyor…". Şifre değiştirme ve hesap silme IP başına 15 dakikada 5. Aşılırsa `429` + `Retry-After` (saniye) başlığı ve standart hata gövdesi: `{ "code": 429, "message": "Çok fazla deneme yaptınız…" }`. Değerler `app.rate-limit.*` ayarlarındadır. IPv6 adresleri /64 bloğuna göre sayılır (aynı ev/telefon hattı tek IP sayılır).

**Süre kuralları:** online istekler 30 dakikalık aralıklarla alınır (09:00, 09:30, …), ama bir saatin listelenmesi için arkasında **en az 1 saat** boşluk olmalı; bekleyen istek 1 saatlik tutulur (15 Kasım, M8). Randevu süresi en az 30 dk, en fazla 8 saattir ve **berber belirler** (onaylarken veya manuel eklerken). Hizmetlerdeki `durationMinutes` sadece tahmindir, onay ekranında öneri olarak kullanılır.

`source`: `ONLINE` (müşteri QR'dan aldı) veya `MANUAL` (berber panelden ekledi).

**"Fark etmez" (staffId boş) istekler:** o saatte en az bir uygun berber boşsa istek alınır ama **berberi işletme sahibi atar**. İstek geçici olarak sahibin üzerinde durur (`staffAssigned: false`); çalışanlar bu isteği görmez, bildirim sadece sahibe gider. Sahip onaylarken `staffId` vermek zorundadır (vermezse `400`). Müşterinin linkinde onaya kadar `staffName: null`, `staffAssigned: false` döner.

---

## 1. Müşteri PWA'sı — `/api/public` (giriş yok)

QR kod şu adresi açar: `{PUBLIC_BASE_URL}/b/{slug}` → PWA bu slug ile aşağıdaki uçları çağırır.

**Akış:** işletmenin profilini göster (galeri, videolar, berberler, hizmetler) → "Randevu iste" → hizmet(ler) seç → berber seç veya "Fark etmez" → gün seç → boş saatlerden birini seç (arkasında en az 1 saat boşluk olanlar) → ad soyad + telefon → istek gönderilir → berber onaylayınca kesinleşir.

### `GET /api/public/businesses/{slug}`
İşletme vitrini: profil, galeri, videolar, çalışma saatleri, hizmetler, berberler.
```json
{
  "name": "Usta Berber", "slug": "usta-berber", "phoneNumber": "0216 123 45 67",
  "address": "...", "bio": "...", "avatarUrl": "...", "coverImageUrl": null, "coverColor": "#1F2937",
  "instagramUrl": "...", "latitude": 40.99, "longitude": 29.02,
  "galleryImages": ["..."], "galleryItems": [{"url": "...", "serviceId": 3, "caption": "Skin Fade"}], "videos": [], "videoItems": [],
  "workStartTime": "09:00:00", "workEndTime": "20:00:00", "closedDays": [7],
  "bookingOpen": true,
  "services": [{ "id": 1, "name": "Saç Kesimi", "description": "...", "price": 300.00, "durationMinutes": 30, "active": true, "sortOrder": 0, "includesServiceIds": [], "imageUrl": null }],
  "staff": [{ "id": 1, "fullName": "Ahmet Usta", "title": "Usta", "bio": null, "avatarUrl": null,
              "experienceYears": 12, "certificates": ["..."], "portfolioImages": ["..."], "portfolioItems": [{"url": "...", "serviceId": 3, "caption": null}], "serviceIds": [1,2,3,4,5] }]
}
```
`bookingOpen=false` ise (abonelik bitti) "Şu an online randevu alınamıyor" gösterin. `closedDays` (1=Pzt … 7=Paz, 20 Ara): işletmenin kapalı günleri **ve bütün aktif personelin izinli olduğu günler** (o gün kimse çalışmaz; uygunluk ucu da o günü `CLOSED` döner). Panel yanıtındaki `closedDays` yalnız işletmenin kendi ayarıdır. Berber seçim ekranında sadece seçilen hizmetlerin hepsini `serviceIds` içinde barındıran berberleri gösterin.

### `GET /api/public/businesses/{slug}/availability/days?serviceIds=1,2&staffId=3&days=14`
Takvimde günleri aktif/gri göstermek için. `staffId` yoksa "fark etmez". `from` (isteğe bağlı) başlangıç günü.
```json
[{ "date": "2026-11-05", "available": true, "freeSlotCount": 23, "reason": null },
 { "date": "2026-11-08", "available": false, "freeSlotCount": 0, "reason": "CLOSED" }]
```
`reason` (11 Kasım): gün neden seçilemiyor, müsaitse `null`. `FULL` dolu · `CLOSED` kapalı gün / personel izinli · `ENDED` bugünün mesaisi bitti · `UNAVAILABLE` randevuya kapalı (abonelik bitmiş ya da rezervasyon aralığı dışı). Panelin `GET /api/panel/availability/days` ucu da aynı alanı döner.

### `GET /api/public/businesses` (11 Kasım)
Web ana sayfasındaki işletme listesi: yayında, aktif ve aboneliği/denemesi süren işletmeler, Türkçe alfabe sırasıyla.
```json
[{ "name": "Usta Berber", "slug": "usta-berber", "avatarUrl": "/uploads/1/a.jpg", "coverImageUrl": null, "address": "…", "latitude": 40.99, "longitude": 29.02, "category": "KUAFOR", "audience": "ERKEK" }]
```
`category` (`KUAFOR` | `GUZELLIK` | `MASAJ_SPA` | `NAIL_ART` (28 Aralık)) ve `audience` (`KADIN` | `ERKEK` | `KARMA`) (16 Kasım): işletme türü ve kitlesi; web listesi bunlara göre süzer. Kayıtta (`register-business`, `social/register`) ve `PUT /api/owner/business` ile verilir; eski kayıtlarda `null`. İşletme sayfası (`/{slug}`) ve sahip yanıtı da aynı iki alanı döner.
`latitude`/`longitude` (16 Kasım) işletme konum girmemişse `null`; web listede harita ve "yakınımdakiler" sıralaması için kullanır.
Sunucu ayarı `DIRECTORY_PAID_ONLY=true` yapılınca deneme sürümündekiler listeden çıkar (yalnız ödeme yapanlar).

### `GET /api/public/businesses/{slug}/availability?serviceIds=1,2&date=2026-11-05&staffId=3`
O günün istek gönderilebilecek saatleri (30 dk aralıkla; arkasında seçilen hizmetlerin **toplam süresi** kadar boşluk olanlar — 22 Kasım; hiçbir hizmette süre yoksa 60 dk, en az 30 dk). Onaylı randevular ve kapatılan saatler düşülür; bekleyen istekler düşülmez. Gün şeridi (`/availability/days`) ve istek oluşturma da aynı süreyi kullanır; bekleyen istek bu süre kadar tutulur.
```json
[{ "time": "09:00:00", "staffIds": [1, 2] }, { "time": "09:30:00", "staffIds": [2] }]
```

### `POST /api/public/businesses/{slug}/appointments` → `201`
```json
{ "staffId": null, "serviceIds": [1, 2], "startTime": "2026-11-05T10:00:00",
  "customerName": "Ali Yılmaz", "customerPhone": "0532 111 22 33", "note": "Biraz geç kalabilirim" }
```
`startTime` müsait saatlerden biri olmalı. `staffId: null` → o saatte boş olan ve en az bekleyen isteği olan berbere gider. İstek `PENDING` olarak oluşur. Cevap:
```json
{ "manageToken": "8f3c…", "businessName": "Usta Berber", "businessSlug": "usta-berber",
  "businessAddress": "...", "businessPhone": "...", "staffName": "Mehmet Kaya",
  "serviceNames": ["Saç Kesimi", "Sakal Tıraşı"], "startTime": "2026-11-05T10:00:00", "endTime": "2026-11-05T10:30:00",
  "totalPrice": 450.00, "status": "PENDING", "rejectReason": null, "cancellable": true,
  "businessLatitude": 40.9901, "businessLongitude": 29.0290 }
```
`businessLatitude`/`businessLongitude`: işletmenin konumu; girilmediyse `null`. Randevu sayfası bunlarla harita kartı ve yol tarifi gösterir.
PWA metni önerisi: "İsteğiniz iletildi. Berber onayladığında randevunuz kesinleşecek." `endTime` ancak `CONFIRMED` olunca kesindir.

Hatalar: `409` saat doldu (listeyi yenileyin) / aynı numarayla 3 aktif istek-randevu var · `400` geçersiz telefon, hizmet berberde yok · `403` abonelik bitti.

**PWA ipucu:** `manageToken`'ı `localStorage`'a kaydedin; "Randevularım" ekranı bunlarla çalışır. Randevu linki olarak `{PUBLIC_BASE_URL}/r/{manageToken}` kullanılabilir (WhatsApp'tan paylaşma vb.).

### `GET /api/public/appointments/{token}`
Randevu özeti (yukarıdaki biçim). Müşteri bu sayfayı açıp durumu takip eder: `PENDING` → bekliyor, `CONFIRMED` → kesin saat, `REJECTED` → uygun değil + `rejectReason`. **Link süresi:** randevu bitiminden 30 gün sonra bu uç `404` "Randevu bulunamadı" döner (PWA "link süresi dolmuş, işletmeden yeni randevu alın" diyebilir).

**"Başka saat seç" (11 Kasım, T10):** yanıtta `serviceIds` (isteğin hizmetleri), `staffId` (müşteri personel seçtiyse; "fark etmez"de `null`) ve `rebookPath` var. `rebookPath` biçimi `/b/{slug}?s=1,2&p=3`: `s` hizmet kimlikleri (virgülle), `p` personel. `REJECTED` ya da `CANCELED` durumunda "Başka saat seç" düğmesi bu yola gitmeli; PWA `/b/{slug}` sayfasında `s`/`p` varsa hizmetleri ve personeli seçip **doğrudan gün/saat adımını** açmalı. Parametreleri okumayan eski PWA'da yalnız işletme sayfası açılır.

### `POST /api/public/appointments/{token}/cancel`
Randevuya 2 saatten fazla varsa iptal eder (`cancellable` alanı bunu söyler). Az kaldıysa `400` + "lütfen işletmeyi arayın".

### Saat önerisi: kabul / ret (30 Kasım, V14)
İşletme onaylı randevunun saatini değiştirince saat hemen değişmez, müşteriye **öneri** gider (panel `reschedule` ucuna bakın). `GET /api/public/appointments/{token}` yanıtında `proposedStartTime`, `proposedEndTime`, `proposedStaffName`, `proposalExpiresAt` (öneri yoksa hepsi `null`). Randevu kabul edilene kadar `startTime` eski saattir.
- **`POST /api/public/appointments/{token}/proposal/accept`** (gövde yok) → randevu yeni saate (ve önerilen personele) geçer, öneri alanları `null`, güncel randevu döner. Saat bu arada dolduysa öneri silinir + `409` "Bu saat artık uygun değil" (randevu eski saatinde kalır). Süresi geçtiyse `400` "Önerinin süresi doldu".
- **`POST /api/public/appointments/{token}/proposal/decline`** (gövde yok) → öneri silinir, randevu eski saatinde kalır.
- Öneri yoksa ikisi de `400` "Bu randevu için bekleyen öneri yok". Hız sınırı iptal ucuyla aynı grup.
- Süre: öneri, eski ve yeni saatten erken olanına **1 saat** kalınca kendiliğinden düşer (işletmeye `PROPOSAL_EXPIRED` bildirimi).

**5 Aralık değişikliği (saat değişikliği isteği):** öneri yapılınca randevu **`PENDING`'e düşer** ve eski saat takvimde boşalır (yeni enum yok: `status=PENDING` + `proposedStartTime` dolu = "işletme saat değişikliği istedi"). Müşteri linkinde üç seçenek:
- `proposal/accept` → önerilen saat, randevu doğrudan `CONFIRMED`.
- **`POST /api/public/appointments/{token}/reschedule`** `{ "startTime": "2026-12-10T14:00:00" }` → müşteri istediği boş saati seçer (aynı personel, aynı süre; boş saatler için `GET /api/public/businesses/{slug}/availability`). Randevu `PENDING` kalır, öneri silinir, işletmeye yeni istek bildirimi gider, işletme yeniden onaylar. Dolu saat `409` (öneri durur, tekrar seçilebilir), geçmiş saat / rezervasyon penceresi dışı `400`, öneri yoksa `400` "Bu randevu için saat değişikliği istenmedi".
- `proposal/decline` = "eski saatte kalayım": eski saat hâlâ boşsa `CONFIRMED` döner; dolduysa öneri silinir, randevu `PENDING` kalır, `409` "Eski saat artık dolu, lütfen yeni bir saat seçin".
- **17 Ara:** Öneri süresi dolarsa (müşteri yanıt vermedi) randevu **`CANCELED`** olur, `rejectReason` = "Saat değişikliği isteğine yanıt verilmedi", işletmeye `PROPOSAL_EXPIRED` ("… randevusu iptal edildi. Gerekirse müşteriyi ara."). Süresi geçmiş öneriye `accept` ya da `reschedule` gelirse de aynı iptal + `400` "Önerinin süresi doldu". Önerilen personel bu arada ayrıldıysa `accept` → `409` "Bu saat artık uygun değil", öneri silinir, randevu öneri yok `PENDING` (işletmenin İstekler listesi). Öneri bekleyen randevuya işletmeye "yanıt bekleyen istek" hatırlatması gitmez ve saatinde "işletme yanıt vermedi" diye düşürülmez.

---

### `GET /paylas/b/{slug}` (link önizlemesi)
WhatsApp, Instagram, Facebook, X, Telegram botları JavaScript çalıştırmaz. Canlıda Caddy bu botların `/b/{slug}` isteğini buraya yönlendirir; işletme adı, açıklaması ve fotoğrafıyla Open Graph etiketli küçük bir HTML döner. Yayında olmayan/olmayan işletme `404`.

### Müşteriye bildirim
Müşteriye SMS **gönderilmez**: 15 Kasım 2026'da tamamen kaldırıldı (kullanıcı kararı; `businesses.sms_enabled` ve `appointments.customer_reminder_sent_at` sütunları V6 ile düştü). Müşteri onay, ret, iptal ve saat değişikliğini yönetim linkinden (`/r/{token}`) görür. WhatsApp bildirimi ileride ayrı olarak eklenecek.

### KVKK saklama süresi
Her gece 03:30'da, randevu tarihinden `app.retention.customer-data-months` (varsayılan 24) ay geçmiş kayıtlarda müşteri adı "Silinmiş müşteri" olur; telefon, not ve ret açıklaması silinir. Tutar, tarih ve hizmet kalır (ciro raporları bozulmaz).

---

## 2. Giriş — `/api/auth`

### `POST /api/auth/login`
```json
{ "email": "owner@demo.com", "password": "123456" }
```
```json
{ "accessToken": "eyJ…", "tokenType": "Bearer", "expiresInMs": 2592000000,
  "role": "OWNER", "staffId": 1, "businessId": 1, "fullName": "Ahmet Usta",
  "businessName": "Usta Berber", "businessSlug": "usta-berber",
  "subscriptionEndsAt": "2027-11-04", "subscriptionActive": true, "trial": false,
  "emailVerified": true, "businessPublished": true }
```
`role`: `ADMIN` | `OWNER` | `STAFF`. Uygulama bu alana göre ekran açar. Yanlış şifre `401`, pasif hesap `401` (pasif bilgisi yalnız şifre doğruysa söylenir; yanlış şifrede her zaman "E-posta veya şifre hatalı").

**Yönetici iki adımlı doğrulama (1 Aralık):** gövdeye isteğe bağlı `"totpCode": "123456"`. Sunucuda `ADMIN_TOTP_SECRET` açıksa yönetici girişinde şifre doğru ama kod yok/yanlışsa `401` + `"errorCode": "TOTP_REQUIRED"` (mesaj "Doğrulama uygulamasındaki 6 haneli kodu girin" / "Doğrulama kodu hatalı"). İstemci bu kodu görünce kod alanını açar, aynı e-posta+şifre+`totpCode` ile tekrar gönderir. Aynı kod iki kez kullanılamaz; yanlış kod hatalı giriş sayılır. İşletme hesaplarını etkilemez.
`emailVerified: false` ise uygulama "E-postanı doğrula" kartını gösterir; `businessPublished: false` iken müşteri sayfası `404` döner.

**`profileHintDismissed`** (30 Kasım, giriş/refresh/kayıt/sosyal yanıtlarının hepsinde, yönetici için `false`): sahip "profil tamamlama" kartını kapattıysa `true`. Kapatmak: **`POST /api/owner/profile-hint/dismiss`** (yalnız sahip, gövde yok) → `204`; tekrar çağrı zararsız. Bilgi hesapta tutulur, başka cihazda da kart kapalı görünür (uygulama açılışta `refresh` çağırıyor).

**`autoRenew`** (26 Aralık, giriş/refresh/kayıt/sosyal/e-posta doğrulama/şifre değiştirme yanıtlarının hepsinde): `true` ise kart aboneliği yürüyor ve süre kendiliğinden uzayacak (`SCHEDULED` ya da `ACTIVE`); uygulama "N gün kaldı / bugün bitiyor" yazmaz, deneme dahil. Kart yoksa, form doldurulmadıysa, ödeme alınamadıysa (`PAST_DUE`), iptal edildiyse ya da durduysa `false`: orada süre gerçekten biter. Yönetici için `false`. Alan yoksa (eski sunucu) `false` sayılır.

### `POST /api/auth/register-business` → `201`
Mobil uygulamada **"İşletme hesabıyla kaydol"**. İşletme + sahip hesabı açılır, 30 günlük (1 ay) deneme başlar, giriş yapılmış olarak döner (cevap login ile aynı).
```json
{ "businessName": "Fade Studio", "fullName": "Can Demir", "email": "can@fade.com",
  "password": "en-az-8-karakter", "phoneNumber": "0539 111 22 33" }
```
Cevapta `trial: true`, `subscriptionEndsAt` deneme bitiş günü, `businessSlug` (`fade-studio`), `emailVerified: false`, `businessPublished: false`. E-posta kullanılıyorsa `409`.
> **Şimdilik e-posta doğrulaması kapalı** (`app.email-verification-required=false`, ortam değişkeni `EMAIL_VERIFICATION_REQUIRED`). Kapalıyken kod gönderilmez; cevapta `emailVerified: true`, `businessPublished: true` gelir ve sayfa hemen yayındadır. Davetle katılan çalışan da doğrulanmış sayılır. Sunucu açılırken daha önce kodu girilmemiş hesaplar doğrulanmış sayılır. Aşağıdaki doğrulama akışı `true` yapılınca geçerlidir.

Sahibin e-postasına **6 haneli doğrulama kodu** gider (24 saat geçerli). **Doğrulanana kadar işletme sayfası müşterilere kapalıdır** (sahte kayıtlar görünmesin); sahip uygulamaya girip her şeyi hazırlayabilir. Yöneticinin açtığı işletmeler direkt yayındadır.
Kayıttan sonra önerilen ilk ekranlar: profil (ad, adres, açıklama, kapak), fotoğraf/video yükleme, hizmetler, çalışma saatleri, QR kod.

### Google / Apple ile giriş ve kayıt (16 Kasım)
Yalnız mobil uygulama (işletme sahibi ve çalışan). Uygulama sağlayıcının kendi giriş ekranından **kimlik jetonu (ID token)** alır ve sunucuya gönderir; sunucu imzayı sağlayıcının açık anahtarıyla, `iss`, `aud` (bizim istemci kimliklerimiz), `exp` ve doğrulanmış e-postayı denetler. Sağlayıcı ayarı boşsa (`GOOGLE_CLIENT_IDS` / `APPLE_AUDIENCES`) o sağlayıcı `400` "… ile giriş şu an kapalı" döner. Hız sınırı: giriş `login`, kayıt `register` kovasıyla.

**`POST /api/auth/social`** → `200`
```json
{ "provider": "GOOGLE", "idToken": "eyJ..." }
```
`provider`: `GOOGLE` | `APPLE`. Cevap:
```json
{ "registrationRequired": false, "session": { /* login cevabıyla aynı */ }, "email": null, "fullName": null }
```
- Hesap önce sağlayıcı kimliğiyle (`sub`), yoksa e-postayla bulunur. **Aynı e-postalı şifreli hesap varsa otomatik bağlanır** (sağlayıcı e-postayı doğruladı) ve hesap doğrulanmış sayılır. Hesabın e-postası önceden doğrulanmışsa şifreyle giriş de çalışmaya devam eder; **doğrulanmamışsa eski şifre ve önceki jetonlar geçersiz olur** (başkasının o e-postayla açtığı hesabı önceden ele geçirme engeli); şifre istenirse "Şifremi unuttum" ile belirlenir.
- Hesap yoksa `registrationRequired: true`, `session: null`, `email` ve `fullName` (Google adı; Apple ad göndermez) dolu döner — **hesap açılmaz**; uygulama işletme adı + telefon sorup aşağıdaki kaydı çağırır.
- Bu e-posta aynı sağlayıcının **başka** bir hesabına bağlıysa `400`. Hesap pasif / işletme durdurulmuşsa `400`. Geçersiz / süresi dolmuş / başka uygulamaya verilmiş jeton `400`.

**`POST /api/auth/social/register`** → `201` (login cevabıyla aynı)
```json
{ "provider": "APPLE", "idToken": "eyJ...", "businessName": "Fade Studio", "fullName": "Can Demir", "phoneNumber": "0539 111 22 33" }
```
E-posta sağlayıcıdan gelir, **doğrulanmış sayılır** (`emailVerified: true`, sayfa yayında). Şifre sorulmaz: hesabın kimseye gösterilmeyen rastgele şifresi olur. Şifre gerektiren işlemler (şifre değiştirme, hesap silme) için önce **"Şifremi unuttum"** ile şifre belirlenir. Bu sağlayıcı hesabıyla zaten kayıt varsa veya e-posta kullanılıyorsa `409`.
> Apple kuralı: iOS uygulamasında Google ile giriş varsa Apple ile giriş de sunulmalı. Apple adı yalnız ilk girişte ve yalnız uygulamaya verir (jetonda yok) — uygulama `fullName` alanını kendisi doldurur. Davet koduyla katılım (`/api/auth/join`) şimdilik yalnız e-posta + şifre.

### `POST /api/auth/verify-email` (giriş gerekli)
`{ "code": "123456" }` → güncel oturum (login cevabıyla aynı, aynı token) — `emailVerified: true`, sahipse `businessPublished: true`. Yanlış/süresi dolmuş kod `400`.

### `POST /api/auth/resend-verification` (giriş gerekli) → `204`
Yeni kod gönderir, öncekini geçersiz kılar. Bir dakika dolmadan tekrar istenirse `429`.

### `POST /api/auth/forgot-password` → `204`
`{ "email": "can@fade.com" }`. Hesap kayıtlıysa 6 haneli sıfırlama kodu (15 dk geçerli) e-postayla gider. **Cevap her durumda `204`'tür** (hangi e-postaların kayıtlı olduğu anlaşılmasın).

### `POST /api/auth/verify-reset-code` → `204` (30 Kasım)
`{ "email": "can@fade.com", "code": "123456" }`. Kod doğruysa `204`, yanlış/süresi dolmuşsa `400` (aynı mesaj). **Kodu harcamaz**: ekran "kodu gir → doğrulandı → yeni şifre" diye iki adım olur, yeni şifre adımında aynı kod `reset-password`'a gönderilir. Yanlış denemeler aynı 5 hak sayacına yazılır.

### `POST /api/auth/reset-password` → `204`
`{ "email": "can@fade.com", "code": "123456", "newPassword": "yeni-sifre-123" }`. Yanlış/süresi dolmuş kod `400`.
Şifre değişince **o kullanıcının bütün eski oturumları (token'ları) geçersiz olur** (kaybolan telefon senaryosu); sahip bir çalışanın şifresini sıfırladığında da aynısı olur.

**Kod kuralları:** tek kullanımlık; yeni kod eskisini geçersiz kılar; 5 yanlış denemede kod yanar; kodlar veritabanında sadece özet (SHA-256) olarak tutulur.

### `POST /api/auth/change-password` → `200` (11 Kasım'dan beri; önce `204`)
```json
{ "oldPassword": "eski-sifre", "newPassword": "yeni-sifre-123" }
```
Yanıt **`/login` ile aynı** (`accessToken`, `refreshToken`, rol, işletme bilgisi…). Şifre değişince **diğer cihazlardaki bütün oturumlar kapanır** (eski erişim ve yenileme jetonları `401`/`400`); bu cihaz yanıttaki yeni jetonları kaydedip devam eder. Mevcut şifre yanlışsa `400`, hiçbir oturum etkilenmez.
Tüm şifreler **en az 8 karakter**.

---

## 3. Berber paneli — `/api/panel` (STAFF ve OWNER)

STAFF her zaman sadece **kendi** takvimini görür. OWNER `staffId` vererek başka berber adına işlem yapabilir; `staffId` vermezse listelerde tüm berberleri görür.

### Yönetim tablosu
**`GET /api/panel/dashboard?date=2026-11-05`** (date boşsa bugün)
```json
{
  "date": "2026-11-05",
  "todayCount": 8, "completedToday": 3, "remainingToday": 4, "pendingCount": 1,
  "nextAppointment": { …AppointmentResponse… },
  "todayRevenue": 1200.00, "expectedTodayRevenue": 2650.00,
  "weekRevenue": 6400.00, "lastWeekSamePeriodRevenue": 5700.00, "weekChangePercent": 12,
  "weekCompletedCount": 19, "occupancyPercent": 64, "freeSlotsToday": 7,
  "todayAppointments": [ …AppointmentResponse… ],
  "staffSummaries": null
}
```
Kart önerileri: "Bugün 8 randevu · 4 kaldı", "Bugün 1.200 ₺ (hedef 2.650 ₺)", "Bu hafta 6.400 ₺ ▲%12", "Doluluk %64", "Sıradaki: 14:30 Ali Y. – Saç Kesimi", "1 onay bekleyen".

### İstatistik (geçmiş randevular)
**`GET /api/panel/stats?from=2026-06-01&to=2026-11-15&staffId=3`**
Üçü de boş bırakılabilir: `to` boşsa bugün (gelecek bir tarih verilirse bugüne çekilir), `from` boşsa `to`nun 5 ay öncesinin ayının 1'i (son 6 ay). `from > to` ya da aralık 366 günden uzunsa `400`. Çalışan yalnız kendi verisini görür; `staffId` yalnız sahibin işine yarar (çalışan başkasını isterse `403`).
Saati henüz gelmemiş randevular ile `PENDING`/`CONFIRMED` durumları istatistiğe **girmez**. Ciro yalnız `COMPLETED` randevulardan gelir.
```json
{
  "from": "2026-06-01", "to": "2026-11-15",
  "totals": { "completedCount": 182, "noShowCount": 9, "canceledCount": 14, "rejectedCount": 5,
              "revenue": 54600.00, "noShowPercent": 5 },
  "months": [{ "month": "2026-06", "completedCount": 28, "noShowCount": 2, "revenue": 8400.00 }],
  "staff": [{ "staffId": 3, "fullName": "Mehmet Kaya", "completedCount": 96, "noShowCount": 4, "revenue": 29100.00 }],
  "topServices": [{ "serviceId": 1, "name": "Saç Kesimi", "count": 120 }],
  "weekdays": [{ "dayOfWeek": 1, "count": 21 }, { "dayOfWeek": 2, "count": 18 }, "… her zaman 7 öğe …", { "dayOfWeek": 7, "count": 0 }]
}
```
`weekdays` (yoğun günler): her zaman 7 öğe, `dayOfWeek` 1 = Pazartesi … 7 = Pazar. `count` = o gün yapılan `COMPLETED` + `NO_SHOW` randevu (koltuk dolu tutulmuş); iptal ve ret sayılmaz. En yoğun gün = en büyük `count`.
- `months`: `from` ayından `to` ayına kadar **her ay** döner; verisi olmayan ay 0 ile gelir, sıra eskiden yeniye.
- `staff`: yalnız en az bir `COMPLETED` ya da `NO_SHOW`'u olan çalışanlar, ciroya göre azalan.
- `topServices`: yalnız tamamlanan randevuların hizmetleri, sayıya göre azalan (eşitlikte ada göre), en fazla 10.
- `noShowPercent`: `noShowCount / (completedCount + noShowCount)`, tam sayıya yuvarlanır; ikisi de 0 ise 0.

### Randevular
**`GET /api/panel/appointments?from=2026-11-03&to=2026-11-09&staffId=2`** (gün/hafta görünümü, en fazla 62 gün)
```json
[{ "id": 15, "staffId": 2, "staffName": "Mehmet Kaya", "customerName": "Ali Yılmaz", "customerPhone": "5321112233",
   "services": [{ "id": 1, "name": "Saç Kesimi", "price": 300.00, "durationMinutes": 30 }],
   "startTime": "2026-11-05T10:00:00", "endTime": "2026-11-05T10:30:00", "durationMinutes": 30,
   "suggestedDurationMinutes": 30, "totalPrice": 300.00, "status": "PENDING", "source": "ONLINE",
   "note": null, "rejectReason": null, "createdAt": "…" }]
```

**İstekleri yönetme (en önemli ekran):**
- **`PATCH /api/panel/appointments/{id}/approve`** — süreyi belirleyip onayla:
  ```json
  { "durationMinutes": 60, "startTime": null, "staffId": null, "totalPrice": null }
  ```
  `durationMinutes` zorunlu (≥30). Flutter'da varsayılan değer `suggestedDurationMinutes`, hızlı seçim: 30 / 45 / 60 / 90 dk. `startTime` verilirse randevu o saate alınır (müşteriye başka saat önermek için). Onaylı başka randevuyla çakışırsa `409`.
- **`PATCH /api/panel/appointments/{id}/reject`** — `{ "reason": "O saatte doluyum, 15:00 uygun" }` (gövde isteğe bağlı)
- Aynı saate gelen birden fazla isteği yan yana gösterin; biri onaylanınca diğerleri `409` alır, reddedilmeli veya başka saate onaylanmalı.

**`POST /api/panel/appointments`** → `201` — manuel randevu (kendi müşterisi, telefonla arayan, dükkana gelen)
```json
{ "staffId": null, "serviceIds": [1], "startTime": "2026-11-05T21:00:00",
  "customerName": "Kendi Müşterim", "customerPhone": "05351234567", "note": null,
  "durationMinutes": 30, "totalPrice": null }
```
- `durationMinutes` **zorunlu** (≥30). Direkt `CONFIRMED` olur.
- Mesai dışına da eklenebilir; sadece başka randevu/kapalı saatle çakışamaz (`409`).
- `customerName` ve `customerPhone` isteğe bağlı (hızlı kayıt: ad boşsa "Müşteri" yazılır). `totalPrice` verilirse hizmet toplamının yerine geçer (indirim vb.).
- Geçmiş bir saate eklenirse direkt `COMPLETED` olur (ciroya yansıtmak için).
- Telefon varsa, paket PRO ve hat açıksa müşteriye otomatik WhatsApp onay/hatırlatma **her zaman** gider. `whatsappOptOut` alanı 21 Ara kaldırıldı (gönderilirse yok sayılır).

**`PATCH /api/panel/appointments/{id}/status`** — `{ "status": "COMPLETED" }`
**`PATCH /api/panel/appointments/{id}/reschedule`** — `{ "startTime": "2026-11-05T15:00:00", "staffId": null }` (sürükle-bırak taşıma; sahip başka berbere de taşıyabilir). **30 Kasım (V14):** randevu `CONFIRMED` ve `customerPhone` doluysa saat DEĞİŞMEZ, müşteriye öneri kaydedilir (kontroller aynı: çakışma `409`, mesai dışı vb.); yanıtta `proposedStartTime`, `proposedEndTime`, `proposedStaffId`, `proposedStaffName`, `proposalExpiresAt` dolu, `startTime` eski. Zaten öneri varsa `409` "Önce mevcut öneriyi iptal edin"; randevuya (ya da önerilen saate) 1 saatten az kaldıysa `400` "Bu randevu için öneri süresi kalmadı". `PENDING` ya da telefonsuz randevu eskisi gibi doğrudan taşınır. **5 Ara:** öneri yapılınca randevu `PENDING` olur, eski saat boşalır, önerilen saat müşteri yanıtlayana kadar dolu sayılır; panel bu durumu `status=PENDING` + `proposedStartTime != null` ile ayırt eder. Bu durumda tekrar `reschedule` → `409` "Önce mevcut öneriyi iptal edin". Panelde dönen her randevuda bu 5 alan var (öneri yoksa `null`).
Panelde dönen her randevuda **`manageUrl`** (30 Kasım): müşterinin randevu sayfası, tam adres `https://hadibakima.com/r/<token>`; işletme öneriyi (ya da hatırlatmayı) WhatsApp'tan bu linkle gönderir. Token yoksa `null`.
**`DELETE /api/panel/appointments/{id}/proposal`** (30 Kasım) — bekleyen öneriyi geri çek → randevu döner; öneri yoksa `400`. 5 Ara: eski saat hâlâ boşsa randevu `CONFIRMED`'e döner, dolduysa `PENDING` istek olarak kalır.
Yeni bildirim tipleri (push + anlık + `GET /api/panel/notifications`): `PROPOSAL_ACCEPTED` (state `DONE`, "Yeni saati kabul etti"), `PROPOSAL_DECLINED` (`INFO`, "Eski saatte kalıyor"), `PROPOSAL_EXPIRED` (`INFO`, "Yanıt vermedi"); `data: { type, appointmentId, date }`. Kabulde 2 saat önce hatırlatması yeni saate göre kendiliğinden kurulur. İptal, ret, onay ve durum değişikliğinde bekleyen öneri silinir; ayrılan çalışana yönelik öneriler de silinir.
**`POST /api/panel/appointments/{id}/reminded`** (gövde yok, 30 Kasım) — işletme müşteriye WhatsApp'tan hatırlattı → randevu döner, `customerRemindedAt` dolu. Yalnız `CONFIRMED` randevuda; diğerlerinde `400`. Panelde dönen her randevuda `customerRemindedAt` alanı var (işaretlenmediyse `null`): satırda "Hatırlatıldı" göstermek için.

**`GET /api/panel/availability?date=2026-11-05&durationMinutes=45&staffId=`** — manuel ekleme ekranında boş saatler: `["09:00:00","09:15:00",…]`

**`GET /api/panel/availability/days?durationMinutes=45&days=14&staffId=3`** — manuel ekleme gün şeridi: `[{ "date": "2026-11-08", "available": false, "freeSlotCount": 0 }, ...]` (kapalı/izinli/dolu gün `available:false`). `staffId` sadece sahip için.

**`GET /api/panel/customers?q=ali`** — daha önce gelmiş müşteriler (otomatik tamamlama). Çalışan sadece kendi randevularındaki müşterileri, sahip işletmenin tüm müşterilerini görür
```json
[{ "name": "Ali Yılmaz", "phone": "5321112233", "visitCount": 4, "lastVisit": "2026-10-28T11:00:00" }]
```

**Müşteri kayıtları ve Müşteri Analizi (V30 `customers` tablosu):**
- `GET /api/panel/customers/directory?q=&filter=ALL|UPCOMING|DUE|NO_SHOW&staffId=` — işletmenin kayıtlı ve randevulu müşteri listesi, ziyaret sayısı, toplam harcama, ortalama ziyaret aralığı (`avgIntervalDays`), beklenen sonraki ziyaret (`expectedNextVisitDate`, `overdueDays`), 0-100 puan (`score`), segment (`GUCLU|DUZENLI|GECIKMIS|RISKLI|YENI`) ve sıradaki onaylı randevu özeti (`nextAppointmentId`, `nextAppointmentStart`, `nextAppointmentRemindedAt`, `nextAppointmentManageUrl`). Çalışan yalnız kendi müşterilerini görür.
- `GET /api/panel/customers/detail?phone=5321112233` — `summary`, en çok aldığı 3 hizmet (`favoriteServices`) ve son 20 randevu (`appointments`).
- `PUT /api/panel/customers` `{ "fullName": "Ali Yılmaz", "phone": "0532 111 22 33", "note": "Kısa kesim, kahve sade" }` — telefon normalize edilerek müşteri kaydı/notu eklenir veya güncellenir (`note` ≤500 karakter; boş/null notu siler).
- `DELETE /api/panel/customers?phone=5321112233` — kayıtlı müşteri notunu/kaydını siler (`204`, yalnız sahip; geçmiş randevulara dokunmaz).

**Seans / Paket Takibi (V31 `session_packages` & `session_package_usages`):**
- `GET /api/panel/packages?status=ACTIVE|COMPLETED|CANCELED|ALL&phone=&q=` — işletmenin seans paketleri (aktifler önce, sonra son güncellenen). İsteğe bağlı telefon (müşteri kartı) ve arama.
- `GET /api/panel/packages/{id}` — paket özeti (`summary`: `totalSessions`, `completedSessions`, `remainingSessions`, `totalPrice`, `paidAmount`, `remainingAmount`, `status`) ve seans kullanım geçmişi (`usages`).
- `POST /api/panel/packages` → `201` `{ "customerName", "customerPhone", "title", "serviceId?", "totalSessions" (1..100), "totalPrice?", "paidAmount?", "expiresOn?", "note?" }` — yeni seans paketi oluşturur (`paidAmount > totalPrice` → `400`).
- `PATCH /api/panel/packages/{id}` — paket adı, toplam seans (`>= completedSessions`), tutar/ödenen tutar, durum, bitiş tarihi veya notu günceller.
- `POST /api/panel/packages/{id}/use` `{ "note?", "usedAt?", "appointmentId?" }` — paketten 1 seans düşer, personel adı ve zamanla geçmişe işler; son seans düşünce otomatik `COMPLETED` olur. İptal edilmiş ya da bitmiş pakette `400`.
- `DELETE /api/panel/packages/{id}/usages/{usageId}` — yanlışlıkla düşülen seansı geri alır, kalan seansları yeniden numaralandırır, paket `COMPLETED` idiyse `ACTIVE` yapar.
- `DELETE /api/panel/packages/{id}` → `204` — paketi ve geçmişini siler (yalnız sahip; çalışan `403`). Hesap silme ve KVKK saklama işine dahildir.

### Saat kapatma (mola, izin, tatil)
- `GET /api/panel/blocks?from=2026-11-01&to=2026-11-30&staffId=`
- `POST /api/panel/blocks` → `201` — `{ "staffId": null, "startTime": "2026-11-10T12:00:00", "endTime": "2026-11-10T13:00:00", "reason": "Öğle arası" }`
- `PATCH /api/panel/blocks/{id}` → `200` + güncel blok — `{ "startTime": null, "endTime": "2026-11-10T14:00:00", "reason": null, "force": false }`. Molayı uzatmak gibi işler için tek adımda güncelleme. Boş (`null`) alan değişmez; `reason: ""` açıklamayı siler. Kurallar `POST` ile aynı: bitiş başlangıçtan sonra, en fazla 60 gün, tamamen geçmişte kalan aralık `400`, yeni aralıkta onaylı randevu varsa `400` (`force: true` ile yine de güncellenir). Çalışan değiştirilemez. Başka işletmenin/çalışanın bloğu `404`.
- `DELETE /api/panel/blocks/{id}` → `204`

### Profil ("sanatını konuştursun")
- `GET /api/panel/me` — kendi profili + işletme özeti (`business.publicUrl`, abonelik, `business.workStartTime`/`workEndTime`: çalışanın saat seçebileceği aralık; 1 Oca 2027: `business.latitude`, `business.longitude`, `business.reminderNote`)
- `PUT /api/panel/me` — boş bırakılan alanlar değişmez:
  ```json
  { "fullName": "Mehmet Kaya", "title": "Berber", "bio": "…", "avatarUrl": "/uploads/1/a.jpg",
    "experienceYears": 6, "certificates": ["…"], "portfolioImages": ["/uploads/1/b.jpg"], "portfolioItems": [{"url": "/uploads/1/b.jpg", "serviceId": null, "caption": null}],
    "workStartTime": "10:00:00", "workEndTime": "18:00:00", "offDays": [1], "useBusinessHours": false }
  Çalışma saati **işletme saatinin içinde** olmalı; dışına taşarsa `400`. İşletme saati sonradan daraltılırsa çalışanın taşan kısmı müsaitlikte kendiliğinden kırpılır (`PUT /api/owner/staff/{id}` için de aynı kural).
  ```
- `PUT /api/panel/me/services` — `{ "serviceIds": [1, 2, 3] }` (yaptığı hizmetler)
- `POST /api/panel/me/portfolio` (multipart, alan adı `files`, birden fazla) — yaptığı işlerin fotoğraf **ve videolarını** yükleyip portfolyoya ekler, güncel profili döner. Videolar da `portfolioImages`/`portfolioItems` listesine girer (alan adı değişmedi); tür uzantıdan anlaşılır (`.mp4/.mov/.webm/.m4v`). Video ≤30 MB, portföyde en fazla 10 video (aşılırsa 400); toplam 60 öğe. (9 Ara) `DELETE /api/panel/me/portfolio?url=/uploads/…` çıkarır.
- `PUT /api/panel/me/portfolio/tag` `{ "url": "/uploads/…", "serviceId": 3, "caption": "Skin Fade" }` — portföy fotoğrafını etiketler; güncel profili döner. `serviceId` yalnız personelin verdiği **aktif** hizmetlerden biri olabilir (değilse 400); portföyde olmayan url 404; ikisi de boşsa etiket kaldırılır.

**Medya etiketi (V19, 8 Ara):** galeri fotoğrafı, işletme videosu ve personel portföy fotoğrafına isteğe bağlı hizmet (`serviceId`) ve kısa başlık (`caption`, ≤80) bağlanır. Eski `galleryImages` / `videos` / `portfolioImages` (`string[]`) aynen kalır; yanında aynı sırayla `galleryItems` / `videoItems` / `portfolioItems` (`[{url, serviceId, caption}]`) döner. Etiket adrese bağlıdır: liste yeniden sıralanır ya da eski istemci düz listeyi aynen gönderirse etiket korunur; medya işletmede hiçbir listede kalmayınca etiketi silinir (aynı url hem galeride hem portföydeyse birinden çıkarmak etiketi korur, 9 Ara). Herkese açık yanıtta pasif (ya da o personelin vermediği) hizmetin `serviceId`'si `null` döner; panelde etiket olduğu gibi görünür. Fiyat/ad için `serviceId`'yi hizmet listesiyle eşleştirin.

- `GET /api/panel/me/delete-account` → `200` `{ "upcomingAppointments": 3 }` (18 Ara) — silmeden önce gösterilecek uyarı için: durumu `PENDING`/`CONFIRMED`, başlangıcı şimdiden sonra olan randevu sayısı (sahip: işletmenin tümü, çalışan: yalnız kendi). Salt okunur, silmeyi engellemez. Yönetici `400`.
- `POST /api/panel/me/delete-account` → `204` — `{ "password": "..." }` (yanlış şifre `400`) YA DA Google/Apple hesabında `{ "provider": "GOOGLE"|"APPLE", "idToken": "..." }` (sağlayıcıdan o an alınmış kimlik jetonu; hesaba bağlı sağlayıcı hesabı değilse `400` "Bu hesap o Google/Apple hesabına bağlı değil"). Çalışan: hesabı kapanır, kişisel bilgileri silinir; onaylı ileri randevusu varsa `409`. Sahip: işletme randevularıyla birlikte bütünüyle silinir (müşteriye bildirim gitmez). Yönetici hesabı silinemez (`400`).
- `POST /api/panel/uploads` (multipart, alan adı `file`) → `{ "url": "/uploads/1/uuid.jpg", "type": "IMAGE" }`. Dönen `url`'yi profil/galeri listesine ekleyip `PUT` ile kaydedin. İzinli: jpg, jpeg, png, webp, heic (≤10 MB), mp4, mov, webm (≤100 MB). İşletme başına toplam 2 GB (`app.upload-quota-mb`); dolarsa `400` "İşletmenin depolama alanı doldu…".

### Bildirim cihazı (push)
Uygulama açılınca telefonun Expo push adresini kaydeder; çıkışta siler. Tekrar kaydetmek zararsızdır, aynı telefonla başka hesaba girilirse cihaz yeni hesaba geçer.
- `POST /api/panel/devices` → `204` `{ "token": "ExponentPushToken[xxxx]", "platform": "android", "installationId": "uuid" }`
  - `installationId` (2 Ara, G-16, en fazla 64): uygulamanın kurulum kimliği (SecureStore'da UUID, çıkışta silinmez). Jeton **başka hesaba** bağlıysa yalnız aynı `installationId` ile taşınır; değilse yine `204` döner ama taşınmaz. Geçiş dönemi: kimliksiz eski kayıtlar hâlâ taşınabilir; alanı göndermeyen eski APK'lar kendi jetonlarını kaydetmeye devam eder.
- `DELETE /api/panel/devices?token=ExponentPushToken[xxxx]` → `204`

Gönderilen bildirimler (alıcılar: randevunun berberi + işletme sahibi). `data` alanı: `{ "type": "REQUEST" | "CANCELED" | "REMINDER", "appointmentId": "15", "date": "2026-11-05" }`
| Ne zaman | Başlık |
|---|---|
| Müşteri istek gönderdi | Yeni randevu isteği — "Ali Yılmaz · Yarın 14:00 · Saç Kesimi" |
| Müşteri linkten iptal etti | Randevu iptal edildi |
| İstek saatine 90 dk kala hâlâ yanıtlanmadı (bir kez) | Yanıt bekleyen istek |
| Onaylı randevuya 2 saat kaldı (`REMINDER`, 30 Kasım) | "13:30 · Mehmet K." — "Saç + sakal · 2 saat sonra. Hatırlatma göndermek için dokun." Bir randevuya bir kez; saat değişirse (taşıma) yeni saat için yeniden. 2 saatten kısa süre kala onaylanan randevuya gönderilmez. |

Saati gelen bekleyen istek dakikada bir çalışan iş tarafından düşürülür (bkz. Randevu durumları).

**Bildirim kaydı (30 Kasım): `GET /api/panel/notifications?date=2026-11-30`** (`date` boşsa bugün) → o gün işletmeye giden bildirimler, en yenisi önce: `[{ "id": 5, "type": "REMINDER", "title": "13:30 · Mehmet K.", "body": "Saç + sakal · 2 saat sonra. Hatırlatma göndermek için dokun.", "appointmentId": 15, "staffId": 3, "createdAt": "2026-11-30T11:30:00", "state": "ACTION", "stateLabel": "Müşteriye hatırlat", "appointmentStatus": "CONFIRMED" }]`. `type`: `REQUEST`, `CANCELED`, `REMINDER`, `STAFF_JOINED`. **Durum (randevunun bugünkü hâline göre sunucu hesaplar):** `state` = `ACTION` (yapılması gereken) / `DONE` (halloldu) / `INFO` (bilgi). `stateLabel`: REQUEST → "Onay bekliyor" (ACTION) · "Onaylandı" · "Reddedildi" · "Süresi doldu" · "İptal edildi"; REMINDER → "Müşteriye hatırlat" (ACTION, randevu henüz başlamadıysa) · "Hatırlatma gönderildi" · "İptal edildi" · "Hatırlatılmadı" (INFO, saati geçti); CANCELED → "İptal edildi" (INFO); diğerleri `null`. **Sıra:** önce tüm `ACTION`'lar, sonra diğerleri; her grupta en yenisi önce. Aynı randevunun aynı türdeki tekrarı (istek + "hâlâ yanıt bekliyor") tek satır. Sahip işletmenin tümünü, çalışan yalnız kendi randevularınınkini görür (`STAFF_JOINED` yalnız sahip). Kayıtlar 90 gün tutulur, sonra silinir (KVKK). Müşteriye uygulamadan bildirim gitmez; müşteriye yalnız işletme WhatsApp'tan yazar.

**Bekleyen + Geçmiş (2 Aralık), aynı uç, yeni parametreler (`?date=` eskisi gibi çalışır):** `GET /api/panel/notifications?state=ACTION&days=7` → son `days` gününün (varsayılan 7, en fazla 30) **hâlâ iş bekleyen** satırları (`state: ACTION`), aynı randevu tek satır (en yenisi), en yenisi önce; rozet = bu listenin uzunluğu. `GET /api/panel/notifications?history=true&days=30&limit=50&before=2026-12-01T10:00:00` → `ACTION` olmayanlar, en yenisi önce; `days` varsayılan 30 (en fazla 90), `limit` varsayılan 50 (en fazla 100); sonraki sayfa için `before` = son satırın `createdAt` değeri. Durum her okumada randevunun o anki hâline göre hesaplanır: onaylanan istek kendiliğinden Bekleyen'den çıkar, Geçmiş'te `DONE` "Onaylandı" görünür. `state` ACTION dışında bir değerse `400`. Yetki aynı (sahip tümü, çalışan kendisininki). Ayrı `tone` alanı yok; olumsuzları `stateLabel` ile ayırın.

### Anlık bağlantı (uygulama açıkken) — `ws(s)://…/api/panel/ws`
Mobil uygulama ön plandayken WebSocket açık tutar; değişiklik olunca saniyesinde haber alır (yenilemeye gerek yok).
- Bağlanırken `Authorization: Bearer <token>` başlığı gönderilir (diğer panel istekleri gibi). Token yoksa/geçersizse bağlantı reddedilir.
- Kural panel ile aynı: **çalışan sadece kendi randevularının olayını**, sahip işletmedeki her olayı alır.
- Sunucu 25 sn'de bir ping atar. İstemci mesaj göndermez.
- Mesajlar (JSON):

| `type` | Ne zaman | `title`/`body` |
|---|---|---|
| `HELLO` | Bağlantı kuruldu (istemci bu arada kaçırdıklarını tazeler) | yok |
| `REQUEST` | Yeni istek veya yanıtlanmamış istek hatırlatması | var → uygulama bildirim gösterir |
| `CANCELED` | Müşteri linkten iptal etti | var |
| `REMINDER` | Onaylı randevuya 2 saat kaldı | var |
| `CHANGED` | Onay, ret, durum değişikliği, taşıma, manuel ekleme, süresi dolan istek | yok → sadece listeler tazelenir |

Ortak alanlar: `appointmentId`, `date` (`2026-11-05`). Uygulama kapalıyken bu bağlantı yoktur; o zaman push bildirimi gider (development build gerekir). Bağlantılar bellekte tutulur (tek sunucu).

### QR kod
**`GET /api/panel/qr?size=720`** — işletmenin randevu sayfasının QR kodu (PNG). Sahip ve çalışan görebilir (çalışan müşterisine gösterir). `/api/owner/qr` da aynı resmi döner.

### Seçim listeleri
- `GET /api/panel/services` — işletmenin aktif hizmetleri
- `GET /api/panel/staff` — işletmenin aktif berberleri (takvim sekmeleri için)

---

## 4. İşletme sahibi — `/api/owner` (sadece OWNER)

- `GET /api/owner/business` — işletme detayı + `publicUrl`, `subscriptionEndsAt`, `daysUntilExpiry` (≤30 ise yenileme uyarısı gösterin)
- `PUT /api/owner/business` — profil, saatler, kapalı günler, galeri sırası, `reminderNote` (V29, 1 Oca 2027: ≤300 karakter WhatsApp hatırlatma notu; `null` değişmez, boşluk temizler), `slug` **değiştirilemez**: mevcut değerden farklı gönderilirse `400` (basılı QR kodlar ve paylaşılan linkler bozulmasın; alan gönderilmeyebilir). Cevapta `trial` ve `daysUntilExpiry` var: denemedeyken "Deneme sürenizin bitmesine X gün kaldı" gösterin.
- `POST /api/owner/business/media` (multipart, alan adı `files`, birden fazla) — fotoğraflar galeriye, videolar videolara eklenir; güncel işletmeyi döner. İzinli: jpg, png, webp, heic (≤10 MB), mp4, mov, webm (≤100 MB). En fazla 60 fotoğraf, 20 video.
- `DELETE /api/owner/business/media?url=/uploads/…` — galeriden/videolardan çıkarır.
- `PUT /api/owner/business/media/tag` `{ "url": "/uploads/…", "serviceId": 3, "caption": "Skin Fade" }` — galeri fotoğrafını ya da videoyu etiketler; güncel işletmeyi döner. `serviceId` işletmenin **aktif** hizmeti olmalı (değilse 400; başka işletmenin hizmeti veritabanı düzeyinde de reddedilir); galeride/videolarda olmayan url 404; `caption` >80 → 400; ikisi de boşsa etiket kaldırılır.
- `GET /api/owner/qr?size=1024` — QR kod PNG (dükkana asılır, Instagram'a konur)
- `GET /api/owner/dashboard?date=` — işletme geneli tablo; `staffSummaries` berber bazında: `{ staffId, fullName, avatarUrl, todayCount, completedToday, todayRevenue, occupancyPercent }`
- Hizmetler: `GET /api/owner/services` (pasifler dahil) · `POST` → `201` `{ "name": "Saç Kesimi", "description": null, "price": 300, "durationMinutes": 30, "sortOrder": 0 }` (`durationMinutes` isteğe bağlı tahmin) · `PUT /{id}` · `DELETE /{id}` (pasife alır, geçmiş randevular bozulmaz). Yeni hizmet tüm aktif berberlere otomatik atanır. Aynı adlı pasif (silinmiş) hizmet varsa yeni kayıt açılmaz, o hizmet yeni bilgilerle geri açılır (yanıttaki `id` eski hizmetin `id`si; geçmiş randevular aynı hizmete bağlı kalır). Aynı adlı aktif hizmet `409`. **Kombo hizmet (28 Kasım):** istekte isteğe bağlı `includesServiceIds` (ör. "Saç + Sakal" → `[1, 2]`); gönderilmezse değişmez, `[]` kombo olmaktan çıkarır. Kendini ya da başka işletmenin hizmetini içeremez (`400`). Yanıtta her hizmette `includesServiceIds` vardır. Müşteri ya da manuel randevuda kombo ile içindeki hizmet birlikte seçilirse `400` (saatler, gün şeridi, istek, manuel ekleme). **Paket kuralları (30 Kasım):** paketin içeriği `PUT` ile istenildiği zaman değişir (hizmet eklenir/çıkarılır); parçalar en az 2, aktif ve kendisi paket olmayan hizmetler olmalı (`400`: "Paket en az 2 hizmetten oluşmalı" / "Pasif bir hizmet pakete eklenemez" / "Bir paket başka bir paketin içine eklenemez"). Var olan tek hizmet `PUT` ile pakete çevrilebilir. Aktif bir paketin parçası `DELETE` ya da `PUT active:false` ile silinemez → `409` `message`: "Bu hizmet şu paketlerde: Saç + sakal. Önce paketi silin ya da hizmeti paketten çıkarın." Paketin kendisi serbestçe silinir, parçalar kalır. **Hizmet fotoğrafı (2 Aralık):** istekte isteğe bağlı `imageUrl`: gönderilmez ya da `null` → değişmez; `""` → kaldırır; yeni değer yalnız işletmenin kendi `/uploads/{businessId}/…` dosyası olabilir (başka işletmenin ya da dış adres `400` "Geçersiz medya adresi"). Yükleme `POST /api/panel/uploads` ile; küçük resim galeriyle aynı `/thumbs/{businessId}/{dosya}?w=240|480` yolundan. Yanıtta her hizmette `imageUrl` (yoksa `null`); `GET /api/public/businesses/{slug}` içindeki `services[]` de dahil. Fotoğraf değişince, kaldırılınca ya da hizmet silinince eski dosya başka yerde kullanılmıyorsa diskten silinir.
- Berberler: `GET /api/owner/staff` · `POST` → `201` `{ "fullName": "…", "email": "…", "password": "…", "phoneNumber": "…", "title": "…", "serviceIds": [] }` (boş = tüm hizmetler) · `PUT /{id}` `{ "active": false }`, saatler, izin günleri, hizmetler, `newPassword` ile şifre sıfırlama.
- **Ünvan (`title`, 9 Ara, V20):** `PUT /api/panel/me`, `POST /api/owner/staff`, `PUT /api/owner/staff/{id}` yalnız şu listeden kabul eder (büyük/küçük harf fark etmez, kanonik yazım saklanır): Personel, Kıdemli personel, Usta, Kalfa, Çırak, Kuaför, Stilist, Renk uzmanı, Güzellik uzmanı, Estetisyen, Manikür uzmanı, Makyaj uzmanı, Masaj terapisti. `"İşletme sahibi"` yalnız sahibe (personele 400). Eski uygulamadan gelen `"Berber"` `"Kuaför"` olarak saklanır (28 Aralık). Listede olmayan → 400; `""` → ünvan silinir. Personelin listede olmayan eski ünvanı aynen geri gönderilirse kabul edilir, değişmez. V20 göçü sahip olmayanlarda sahip/patron/yönetici/müdür geçen ünvanları boşalttı.
- **Çalışan daveti** (önerilen yol: berber şifresini kendisi belirler):
  - `POST /api/owner/invites` `{ "fullName": "Can Demir" }` (isim isteğe bağlı) → `201` `{ "id", "code": "K7M42P", "displayCode": "K7M-42P", "fullName", "link": "https://alanadi/davet/K7M-42P", "createdAt", "expiresAt" }`. Kod tek kullanımlık, 7 gün geçerli; en fazla 20 bekleyen davet.
  - `GET /api/owner/invites` bekleyenler · `DELETE /api/owner/invites/{id}` → `204` iptal.
  - Berber tarafı (giriş yok): `GET /api/auth/invites/{kod}` → `{ "code", "businessName", "businessAvatarUrl", "fullName" }` (kod büyük/küçük harf, tireli/tiresiz kabul) · geçersiz/kullanılmış/iptal/süresi dolmuş → `404`.
  - `POST /api/auth/join` `{ "code", "fullName", "email", "password", "phoneNumber"? }` → `201` giriş cevabı (`/login` ile aynı, `role: STAFF`). Hesap işletmeye bağlanır, tüm hizmetler atanır, e-postaya doğrulama kodu gider, sahibe "Ekibe yeni personel katıldı" bildirimi (push + anlık `STAFF_JOINED`). E-posta kullanılıyorsa `409`.
  - Hız sınırı: kod sorgusu girişle, katılım kayıtla aynı sınırda.
- **Kasa / Gelir-Gider Takibi (V32 `cash_entries`, yalnız OWNER):**
  - `GET /api/owner/cash?from=YYYY-MM-DD&to=YYYY-MM-DD` — varsayılan bu ayın 1'i → bugün (en fazla 366 gün). Dönen özet: tamamlanan randevu geliri (`appointmentIncome`, `completedAppointmentCount`), manuel gelirler (`manualIncome`), toplam gelir (`totalIncome`), toplam gider (`totalExpense`), net kasa (`netCash`), aktif seans paketlerinden bekleyen alacak (`pendingPackageReceivable`, `pendingPackageCount`), ödeme yöntemi kırılımı (`byPaymentMethod`: `CASH|CARD|TRANSFER`), kategori bazlı gider dağılımı (`expenseByCategory`) ve hareket listesi (`entries`).
  - `POST /api/owner/cash` → `201` `{ "entryType": "INCOME|EXPENSE", "category": "PRODUCT_SALE|PACKAGE_PAYMENT|OTHER_INCOME|SUPPLIES|RENT|BILLS|SALARY|EQUIPMENT|OTHER_EXPENSE", "paymentMethod": "CASH|CARD|TRANSFER", "amount": 450, "entryDate?": "2027-01-02", "description?": "Boya siparişi" }`. Kategori ile hareket türü uyuşmazsa `400`.
  - `PATCH /api/owner/cash/{id}` — hareketi günceller (`404` başka işletme).
  - `DELETE /api/owner/cash/{id}` → `204` — hareketi siler. Hesap silmeye dahildir.
- **Doğrulanmış Müşteri Değerlendirmeleri (V33 `appointment_reviews`):**
  - `POST /api/public/appointments/{token}/review` `{ "rating": 1..5, "comment?": "≤500" }` → `201` `ReviewResponse` (yalnız `COMPLETED` randevuda, 1 kez, müşteri adı KVKK uyumlu maskelenir `"Selin Y."`; tekrar `409`, tamamlanmamışsa `400`). `GET /api/public/appointments/{token}` yanıtında `review` alanı döner.
  - `GET /api/public/businesses/{slug}/reviews?limit=20` → `{ "averageRating", "reviewCount", "distribution": [c1..c5], "reviews" }`. Ayrıca `GET /api/public/businesses/{slug}` yanıtında `averageRating` ve `reviewCount` yer alır.
  - `GET /api/panel/reviews` → işletmenin tüm değerlendirmeleri (özet + liste).
  - `PUT /api/owner/reviews/{id}/reply` `{ "reply": "≤500" }` (yalnız OWNER) → değerlendirmeye işletme yanıtı ekler/günceller (boş gönderilirse yanıtı siler). Hesap silme ve KVKK saklama işine dahildir.

---

## 5. Platform yöneticisi — `/api/admin` (sadece ADMIN)

Giriş: `ADMIN_EMAIL` / `ADMIN_PASSWORD` ortam değişkenleri (dev profilinde `admin@randevu.app` / `admin12345`; canlıda tanımlanmazsa yönetici girişi kapalı).

- `GET /api/admin/businesses` — tüm işletmeler, sahipleri, abonelik durumu, `published` (sayfa yayında mı)
- `POST /api/admin/businesses` → `201` — işletmeyi senin açman gerekirse (varsayılan ücretli ve yayında; `"trial": true` gelirse `TRIAL_DAYS` günlük ücretsiz denemeyle açılır, `subscriptionYears` yok sayılır, sayfa sahibi e-postasını doğrulayınca yayına girer; isteğe bağlı `plan`):
  ```json
  { "businessName": "Klas Kuaför", "slug": null, "ownerFullName": "Ayşe Yılmaz",
    "ownerEmail": "ayse@klas.com", "ownerPassword": "geciciSifre", "ownerPhone": "0532…", "subscriptionYears": 1 }
  ```
  `slug` boşsa addan üretilir (`klas-kuafor`). Sahip bu bilgilerle mobil uygulamaya girip profilini doldurur.

### İşletme profilini yönetici düzenler (1 Aralık)
Pilot işletmeyi kurarken sahibin hesabına girmeden profil doldurmak için. Hizmet, fiyat, personel ve abonelik bu uçlarla değişmez; sahip adına giriş yok.
- `GET /api/admin/businesses/{id}/profile` → `GET /api/owner/business` ile aynı `BusinessResponse`. Olmayan işletme `404`.
- `PUT /api/admin/businesses/{id}/profile` → gövde ve kurallar `PUT /api/owner/business` ile **aynı** (aynı doğrulama; boş alan değişmez; `slug` farklıysa `400`; medya adresleri o işletmenin dosyaları olmalı). Yanıt güncel `BusinessResponse`.
- `POST /api/admin/businesses/{id}/media` (multipart, alan adı `files`, çoklu) ve `DELETE /api/admin/businesses/{id}/media?url=…` → sahibin `/api/owner/business/media` uçlarıyla aynı davranış ve yanıt (`BusinessResponse`). İstekteki `/uploads` yerine sahip ucuyla birebir aynı yapı seçildi: web aynı yükleme bileşenini kullanabilir. Logo için: önce yükle (galeriye eklenir), sonra `PUT …/profile` `{ "avatarUrl": "<o adres>" }`.
- İşlem kaydı (`GET /api/admin/audit`): `PROFIL_DUZENLENDI` (detay: değişen alanlar, ör. `çalışma saatleri: 09:00-19:00 → 10:00-20:00; adres değişti`), `FOTO_YUKLENDI`, `MEDYA_SILINDI`. Hiçbir şey değişmediyse kayıt ve bildirim yok.
- Sahibe bildirim: tür `ADMIN_PROFILE_EDIT`, başlık "HadiBakıma ekibi profilini güncelledi", metin "Değişenler: adres, çalışma saatleri"; push + anlık + `GET /api/panel/notifications` (state `INFO`, `stateLabel` null); `data: { type }`.
- **Paket bitiş uyarısı (18 Ara):** her sabah 10:00 (İstanbul) paketi 7 gün sonra, yarın ya da dün biten aktif işletmenin sahibine bildirim: tür `SUBSCRIPTION`, başlık "Paketin 7 gün sonra bitiyor" / "Paketin yarın bitiyor" / "Paketin sona erdi" (denemede "Deneme süren …"); push + anlık + `GET /api/panel/notifications` (state `INFO`); `data: { type }`. Uygulama dokununca Paketim ekranını açar. **26 Ara:** bu uyarı `platform` değeri `ios` olan cihaza push olarak gitmez (App Store 3.1.1); aynı kişinin Android cihazına ve platformu bilinmeyen eski kayıtlara gider. Kayıt ve anlık olay platformdan bağımsızdır, iPhone uygulaması `SUBSCRIPTION` türünü listede ve anlık bildirimde kendisi gizler. Kartı yenilenecek işletmeye (`autoRenew`) "bitiyor" yerine "Paketin yarın yenileniyor" / "Ücretsiz süren … bitiyor, ücret kayıtlı kartından çekilecek" gider.
- **WhatsApp müşteri mesajları (18 Ara, sözleşme değişikliği yok):** hat açılınca (`WHATSAPP_ENABLED=true` + token + numara kimliği) müşteriye otomatik onay ve hatırlatma gider; kapalıyken hiçbir şey gitmez. Müşteri hatırlatmadaki düğmeye basınca: **Geliyorum** → randevu değişmez (açık uygulamalar `CHANGED` ile tazelenir); **Gelemiyorum / Başka güne al** → iptal süresi geçmediyse randevu müşteri iptali olur (mevcut `CANCELED` bildirimi); geçtiyse randevu **iptal edilmez**, işletmeye yeni bildirim: tür `CUSTOMER_CANT_COME`, başlık "Mehmet K. gelemeyeceğini bildirdi", metin "… randevusu. İptal süresi geçtiği için otomatik iptal edilmedi; müşteriyi ara."; push + anlık + `GET /api/panel/notifications` — randevu onaylı ve ileri tarihliyse state `ACTION` / `stateLabel` "Müşteriyi ara", sonra `DONE` ("İptal edildi", "Geldi", "Gelmedi") ya da `INFO` ("Saati geçti"); `data: { type, appointmentId, date }`.
- `GET /api/public/whatsapp/webhook` ve `POST /api/public/whatsapp/webhook` — **yalnız Meta içindir** (frontend kullanmaz). GET: `hub.verify_token` = `WHATSAPP_VERIFY_TOKEN` ise `hub.challenge` döner, değilse `403`. POST: `X-Hub-Signature-256` (`WHATSAPP_APP_SECRET` ile HMAC-SHA256) tutmazsa `403`, tutarsa her durumda `200`.
- **WhatsApp ayarları (18 Ara, sözleşme değişikliği — yeni alanlar, hepsi geriye uyumlu):**
  - **21 Ara değişikliği (kullanıcı kararı 20 Ara): kapatma seçenekleri kalktı, PRO'da onay ve hatırlatma her zaman gider.** `BusinessResponse.whatsappEnabled`, `PUT /api/owner/business` içindeki `whatsappEnabled`, müşteri formundaki ve elle randevudaki `whatsappOptOut` **kaldırıldı**. Eski istemci bu alanları göndermeye devam ederse yok sayılır (hata vermez). DB sütunları duruyor ama okunmuyor. Tek durdurma yolu: müşteri İSTEMİYORUM yazar (aşağıda).
  - `BusinessResponse` (`GET/PUT /api/owner/business`, panel): `whatsappAvailable` (HadiBakıma hattı açık mı).
  - `PublicBusinessResponse` (`GET /api/public/businesses/{slug}`): `whatsappMessages` — hat açık **ve** paket PRO ise `true` (müşteriye otomatik mesaj gidecek demek; formda kutu yok, gerekirse bilgi notu için kullanılır).
  - `AppointmentResponse` (panel): `customerReply` — müşterinin bu randevu saati için WhatsApp cevabı `GELIYORUM` / `GELEMIYORUM` / `BASKA_GUN`; cevap yoksa ya da randevu sonradan taşındıysa `null`. Uygulama kartta "Geleceğini onayladı" / "Gelemeyeceğini bildirdi" gösterebilir.
  - Mesajlarda "Bildirim istemiyorum" düğmesi **yok** (21 Ara kaldırıldı). "İSTEMİYORUM" yazan numaraya hiçbir işletmeden mesaj gitmez, "BAŞLAT" yazınca açılır (`whatsapp_opt_outs`, V25).
  - **Paket (18 Ara, kullanıcı kararı): otomatik WhatsApp yalnız PRO.** `BusinessResponse.whatsappAllowed` ve `GET /api/panel/me` → `business.whatsappAllowed` + `business.whatsappAvailable`. Başlangıç pakette mesajlar gönderilmez (kayıt `SKIPPED`, "paket otomatik WhatsApp içermiyor"), `whatsappMessages` false; uygulama ayar yerine "Pro pakette" kilidi gösterir. Eski yol sürer: 2 saat kala personele `REMINDER` bildirimi. PRO'da otomatik hatırlatma çalışıyorsa bu personel bildirimi **gitmez** (müşteriye iki mesaj gitmesin); hat kapalı, numara İSTEMİYORUM listesinde, telefon yok ya da o saat için `FAILED` gönderim varsa eski yol yedek olarak çalışır.
- Sahip ya da personel jetonuyla `403`.
- **Arayüz:** PWA'da `/yonetim` (bağlantı verilmez, arama motorlarına kapalı). Liste, arama, filtreler (denemede, 14 günde bitiyor, süresi doldu, durdurulmuş, yayında değil), +1 yıl, tarih, durdur/aç, yayına al, yeni işletme.
- **Kart durumu (26 Ara):** listedeki her işletmenin (ve `POST` / `PATCH` yanıtının) sonunda `card`: hiç kart bağlanmamışsa `null`, yoksa `{ status, nextChargeOn, graceEndsOn }`. `status`: `SCHEDULED` (kart alındı, süre bitince ilk çekim), `ACTIVE`, `PAST_DUE` (ödeme alınamadı, ek süre `graceEndsOn` günü biter, her gün yeniden denenir), `CANCELED` (iptal edildi, `subscriptionEndsAt` gününe kadar açık), `STOPPED` (ek sürede de ödeme alınamadı, kart aboneliği bitti). `nextChargeOn` yalnız `SCHEDULED` ve `ACTIVE` iken doludur. iyzico kimliği ve kart bilgisi dönmez.
- Listede ayrıca `ownerPhone`, `appointmentsLast30Days` (son 30 günde gelen istek + elle eklenen randevu; işletme sistemi kullanıyor mu) döner.
- `PATCH /api/admin/businesses/{id}` — `{ "extendYears": 1 }` ödeme geldi, 1 yıl uzat (deneme biter, `trial=false`) · `{ "extendMonths": 1 }` 1 ay uzat (1-12, aynı kural; `extendYears` ile birlikte gelirse `400`) · `{ "endsAt": "2027-12-31" }` tarih ayarla · `{ "trial": false }` · `{ "active": false }` durdur (girişler ve vitrin kapanır) · `{ "published": true|false }` müşteri sayfasını elle yayına al / kaldır (e-postasını doğrulayamayan işletme ya da sahte kayıt için)

Liste `trial` alanını içerir: deneme süresi biten işletmeleri arayıp satış yapabilirsin.

**Yönetim paneli genişletmesi (29 Kasım):**
- Listedeki her işletmenin sonunda: `followUpOn` (tekrar ara tarihi, `null` olabilir), `lastSeenAt` (işletmeden birinin son girişi / uygulamayı açıp oturum yenilemesi; hiç yoksa `null`).
- `PATCH /api/admin/businesses/{id}` ayrıca `{ "followUpOn": "2026-12-05" }` ve `{ "clearFollowUp": true }` alır.
- `DELETE /api/admin/businesses/{id}` gövde `{ "confirmSlug": "<işletmenin slug'ı>" }` → `204`. İşletmeyi **bütünüyle ve geri alınamaz** siler (çalışanlar, hizmetler, randevular, davetler, dosyalar; ödeme kayıtları işletmesiz kalır). İşletme önce durdurulmuş olmalı (`active=false`), değilse `400`; slug tutmazsa `400`; yoksa `404`. Denetim kaydına `DELETE` düşer.
- `GET /api/admin/overview` → `{ totalBusinesses, activeTrials, paying, trialsEndingIn7Days, expired, stopped, newLast7Days, usedLast30Days, revenueThisMonth, revenueLastMonth, followUpsDue: [<liste öğesi>], cardDuplicates: [<işlem kaydı>] }`. `followUpsDue` = takip tarihi bugün ya da geçmiş olanlar, tarihe göre sıralı.
- **Fatura bilgisi:** `GET /api/admin/businesses/{id}/invoice-profile` → `200` `{ type, firstName, lastName, companyTitle, taxNumber, taxOffice, phone, address, city, updatedAt }`; hiç girilmemişse `204`, olmayan işletme `404`. TC kimlik no bulunmaz.
- **Ödeme defteri:** `POST /api/admin/businesses/{id}/payments` → `201` `{ "amount": 1500, "paidOn": "2026-11-29", "method": "HAVALE|NAKIT|KART|DIGER", "note": "…", "extendYears": 1 }` (`note`, `extendYears` isteğe bağlı; `extendYears` verilirse abonelik de uzar, ayrı PATCH gerekmez); aylık ödemede `extendYears` yerine `extendMonths` (1-12). Yanıt: `{ id, businessId, businessName, amount, paidOn, method, note, createdBy, createdAt }`. `GET /api/admin/businesses/{id}/payments` (yeniden eskiye) · `GET /api/admin/payments?from=&to=` (tüm ödemeler; varsayılan son 12 ay) · `DELETE /api/admin/payments/{paymentId}` → `204` (yanlış giriş). İşletme silinse de ödeme kaydı kalır (`businessId` `null` olur, `businessName` durur).
- **Notlar:** `POST /api/admin/businesses/{id}/notes` → `201` `{ "text": "Aradım, pazartesi ödeyecek" }` (en çok 1000 karakter) · `GET /api/admin/businesses/{id}/notes` → `[{ id, text, createdBy, createdAt }]` (yeniden eskiye) · `DELETE /api/admin/notes/{noteId}` → `204`.
- **İşlem kaydı:** `GET /api/admin/audit?limit=100` (1–500, isteğe bağlı `&businessId=5` yalnız o işletme) → `[{ id, actor, businessId, businessName, action, detail, createdAt }]`. `action`: `ISLETME_ACILDI`, `ABONELIK_GUNCELLENDI`, `ODEME_EKLENDI`, `ODEME_SILINDI`, `NOT_EKLENDI`, `NOT_SILINDI`, kart aboneliğinde `KART_FORMU`, `KART_BAGLANDI`, `KART_ODEMESI`, `KART_DURDU`, `KART_IPTAL`, `KART_FAZLA` (ikinci abonelik açılmış ya da kart bağlanırken işletme silinmiş; çekim olduysa iyzico panelinden **elle iade** gerekir; `detail` iyzico abonelik numarasını içerir). Her kayıtta `resolvedAt`, `resolvedBy` (26 Ara, V28): yalnız kapatılmış `KART_FAZLA` kaydında dolu. `actor` = işlemi yapanın e-postası; kart çekimlerinde `iyzico`.
- **Elle iade bekleyenler (26 Ara):** `GET /api/admin/overview` yanıtının sonunda `cardDuplicates`: kapatılmamış `KART_FAZLA` kayıtları (işlem kaydıyla aynı biçim, eskiden yeniye). Yönetici kapatana kadar kalır; `followUpOn`, işletmenin durdurulması ya da silinmesi gizlemez (`businessId` artık olmayan bir işletmeyi gösterebilir ya da `null` olabilir). Kapatma: `PATCH /api/admin/audit/{id}` `{ "resolved": true }`, geri alma `{ "resolved": false }` → güncel kayıt. `KART_FAZLA` dışındaki kayıt ya da boş `resolved` `400`, olmayan kayıt `404`.

Abonelik/deneme bitince: vitrin açık kalır ama `bookingOpen=false`, online ve manuel yeni randevu `403`; sahip ve berberler giriş yapıp geçmişi görmeye devam eder.

---

## Çalıştırma

**Geliştirme:** `tools\dogrula.bat` (dev profiliyle açar). Elle açmak için `SPRING_PROFILES_ACTIVE=dev` verin, örn. PowerShell'de:
`$env:SPRING_PROFILES_ACTIVE='dev'; .\mvnw.cmd spring-boot:run`
1. PostgreSQL 17 çalışıyor olsun. Dev profili `hadibakima_dev` veritabanını kullanır. Yerelde `toolseritabani-baslat.bat` ile açılır (Docker gerekmez); Docker tercih edilirse `docker compose -f docker-compose.dev.yml up -d db`.
2. **Şemayı Flyway kurar** (`src/main/resources/db/migration/V1__baslangic_semasi.sql`). Hibernate artık tablo değiştirmez. Yeni alan/tablo gerekince `V2__aciklama.sql` gibi yeni dosya eklenir; çalışmış dosyalar asla değiştirilmez.
   Eski `db_randevu_v3` (Hibernate'in kurduğu) artık kullanılmaz, silinebilir.
3. Dev profilinde örnek işletme oluşur: `usta-berber` · sahip `owner@demo.com` / `123456` · berber `mehmet@demo.com` / `123456` · yönetici `admin@randevu.app` / `admin12345`.
4. `MAIL_HOST` verilmezse doğrulama/sıfırlama kodları e-postayla gitmez, **backend günlüğüne yazılır** (`[E-POSTA KAPALI …]` satırı).
5. Testler: `mvnw test` (H2 bellek içi veritabanı, `MODE=PostgreSQL`; Flyway betikleri aynen çalışır, PostgreSQL kurulu olması gerekmez).

**Canlı kurulum (sunucu, alan adı, HTTPS, yedek): `deploy/KURULUM.md`.** Profil vermeyin (ya da `prod`). `application.properties` içinde hiçbir gizli değer yoktur; aşağıdaki değişkenler zorunludur.
Uygulama açılırken `StartupSafetyCheck` denetler: geliştirme JWT anahtarı, kısa/varsayılan yönetici şifresi, açık `SEED_DEMO`, `MAIL_HOST` eksikliği veya `https` olmayan `PUBLIC_BASE_URL` varsa **açılmaz** ve neyin düzeltileceğini yazar.

### Ortam değişkenleri (canlı)

| Değişken | Açıklama |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL bağlantısı (zorunlu), örn. `jdbc:postgresql://localhost:5432/hadibakima` |
| `JWT_SECRET` | base64, en az 32 byte, **gizli** (zorunlu). Üret: `openssl rand -base64 48` |
| `PUBLIC_BASE_URL` | PWA adresi, QR bunu gösterir (örn. `https://randevu.app`) |
| `CORS_ORIGINS` | PWA adres(ler)i, virgülle |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Platform yöneticisi girişi (şifre en az 12 karakter). Boşsa yönetici girişi kapalı |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | SMTP (Brevo, Mailgun, Amazon SES…). Doğrulama ve şifre sıfırlama kodları için |
| `UPLOAD_DIR` | Yüklenen dosyaların klasörü, varsayılan `uploads` |
| `TRIAL_DAYS` | Deneme süresi (gün), varsayılan 30 |
| `SEED_DEMO` | Sadece dev profilinde etkili; canlıda açıksa uygulama açılmaz |
| `PUSH_ENABLED` | Berbere bildirim gönderimi, varsayılan `true` |
| `EXPO_ACCESS_TOKEN` | İsteğe bağlı; Expo hesabında push güvenliği açıksa |
| `GOOGLE_CLIENT_IDS` | Google ile giriş: Google Cloud OAuth istemci kimlikleri (Android, iOS, web; virgülle). Boşsa kapalı |
| `APPLE_AUDIENCES` | Apple ile giriş: iOS paket kimliği (bundle id), varsa Services ID (virgülle). Boşsa kapalı |

### Sonraki adımlar (henüz yok)
- Müşteriye WhatsApp bildirimi (SMS 15 Kasım'da kaldırıldı; berbere push bildirimi var)
- Birden fazla sunucuya çıkılırsa hız sınırı sayaçlarının Redis'e taşınması (`RateLimiter`)
- Dosyaların S3 / Cloudinary'e taşınması (sadece `FileStorageService` değişir)

## Abonelik paketi (V21, 9 Ara)

| Paket (`plan`) | Aktif personel (sahip dahil) | Video (işletme + portföy) | İstatistik (`GET /api/panel/stats`) | Sesle randevu (mobil) |
|---|---|---|---|---|
| `BASLANGIC` | 2 | var (20 Ara'dan beri) | yok | yok |
| `PRO` | sınırsız | var | var | var |

- İki paket var (V22, 9 Ara: PREMIUM kaldırıldı, olanlar PRO'ya geçti). **20 Ara (kullanıcı kararı):** video iki pakette de var; WhatsApp ayrımı: `BASLANGIC`'te işletme hazır mesajı uygulamadan WhatsApp'la kendisi gönderir, `PRO`'da HadiBakıma hattı otomatik gönderir (`whatsappAllowed`). Yeni işletme (deneme ya da yöneticinin açtığı, plan verilmezse) `PRO`.
- `GET /api/owner/business` ve `GET /api/panel/me` → `business`: `plan`, `maxStaff` (`null` = sınırsız), `videoAllowed`, `statsAllowed`, `voiceAllowed`. Arayüz kilitli özellikleri bununla gösterir. `voiceAllowed` (10 Ara) yalnız arayüz kilididir: ses telefonda çözülür, randevu `MANUAL` kaydedilir, backend 403 vermez.
- Sınır aşılırsa **403** ve Türkçe mesaj: yeni personel (`POST /api/owner/staff`, davetle katılma, pasif personeli yeniden aktifleştirme), video yükleme ya da video listesine yeni url, istatistik.
- Paket düşürülünce hiçbir şey silinmez ya da gizlenmez; yalnız sınırın üstüne yeni ekleme engellenir.
- Yönetici: `PUT /api/admin/businesses/{id}` gövdesinde `"plan": "PRO"`; `POST` (işletme açma) gövdesinde isteğe bağlı `plan`. Yönetici listesi yanıtında `plan`. Fiyat backend'de tutulmaz.

## Kartla otomatik abonelik (V26, 25 Ara) — `/api/owner/card-subscription` (sadece OWNER)

Yalnız **web** sayfası (`/abonelik`) kullanır; mobil uygulamada bağlantısı ve yönlendirmesi olmaz. Kart bilgisi hiçbir zaman bize gelmez, iyzico'nun formuna yazılır.

- `GET /api/owner/card-subscription` → `{ available, status, plan, period, nextChargeOn, graceEndsOn, endsAt, trial, chargesNow, currentPlan }`
  - `available` false ise kartla ödeme kapalıdır (iyzico anahtarları ya da plan kodları girilmemiş); form gösterilmez.
  - `status`: `null` (kayıtlı kart yok), `SCHEDULED` (kart alındı, süre bitince çekilecek), `ACTIVE`, `PAST_DUE` (ödeme alınamadı, `graceEndsOn` gününe kadar açık).
  - `period`: `AYLIK` | `YILLIK`. `nextChargeOn`: sıradaki çekim günü. Kart yokken "kart girilirse ilk ücret ne zaman çekilir" bilgisidir; `chargesNow` true ise ücret kart girilince hemen çekilir. Ödeme sayfası bunu onaydan önce göstermelidir. `currentPlan` (27 Ara): işletmenin şu an kullandığı paket; `plan` ise kart aboneliğinin paketidir.
- `POST /api/owner/card-subscription/checkout` `{ "plan": "PRO", "period": "AYLIK", "firstName", "lastName", "phone", "identityNumber", "address", "city", "termsAccepted": true, "invoiceType": "SAHIS|SIRKET", "companyTitle", "taxNumber", "taxOffice" }` → `{ token, content, chargesNow }`
  - `content`: iyzico'nun kart formu betiği; sayfada çalıştırılır. Form 30 dakika geçerli.
  - `400` alan hatası, sözleşme onayı yok, kart formu açılamadı, iyzico'ya ulaşılamadı ya da ödenmiş Pro süresi sürerken `BASLANGIC` seçildi (27 Ara; denemede ve süre bitince serbest) · `409` kayıtlı kart zaten var · `429` 15 dakikada 10'dan fazla form.
  - `identityNumber` (TC kimlik no) yalnız iyzico'ya iletilir; saklanmaz, günlüğe yazılmaz. Şirket faturasında yetkili kişinin numarasıdır (iyzico zorunlu tutar).
  - Fatura: `invoiceType` gelmezse `SAHIS`. `SIRKET` ise `companyTitle` (en çok 200), `taxNumber` (10 haneli geçerli vergi no) ve `taxOffice` (en çok 100) zorunlu, yoksa `400`. `SAHIS` ise `taxOffice` isteğe bağlı, unvan ve vergi no yok sayılır. Bilgiler kart formu açılınca işletme başına tek kayıt olarak saklanır, yenisi eskisinin yerine geçer.
- `POST /api/owner/card-subscription/card` → `{ token, content, chargesNow }`: kart değiştirme formu. `PAST_DUE` iken yeni kart kaydedilince ödeme aynı gün yeniden denenir.
- `DELETE /api/owner/card-subscription` → `204`: iptal. Ödenmiş süre sonuna kadar açık kalır, iade yapılmaz. Kayıtlı kart yoksa `404`. Paket ya da dönem değiştirmek = iptal + yeni kart girişi (yeni paket ödenmiş süre bitince başlar).
- **Kart sayfasından dönüş:** iyzico tarayıcıyı `/abonelik?sonuc=tamam|hata|bekliyor` adresine döndürür. `bekliyor`: iyzico'ya ulaşılamadı ya da ödemenin sonucu henüz gelmedi; en geç bir saat içinde işlenir.
- `POST /api/public/iyzico/callback` ve `POST /api/public/iyzico/webhook` **yalnız iyzico içindir** (frontend kullanmaz). Webhook `X-IYZ-SIGNATURE-V3` imzası tutmazsa `403`; gövdeye güvenilmez, abonelik iyzico'dan yeniden sorulur.
- **Nasıl işler:** saatte bir (`xx:05`) iyzico'dan sorulur; süreyi yalnız başarılı dönem uzatır ve ödeme `KART` yöntemiyle kendiliğinden kaydedilir (`createdBy: "iyzico"`, panelden silinemez, `400`). Ödeme alınamazsa sahibe bildirim + e-posta gider, günde bir (10:00'dan sonra) yeniden denenir, 3 gün sonunda abonelik biter.
- Yönetici işletmeyi durdurursa ya da hesap silinirse kart aboneliği iyzico'da da iptal edilir.
- **Yenileme haberi (26 Ara, sözleşme değişikliği yok):** yenilemeden 1 gün önce (yıllıkta ve ücretsiz ayda 7 gün önce de) sahibe 10:05'ten sonra WhatsApp şablonu `abonelik_yenileme` gider; paket fark etmez. Hat kapalıysa, gönderilemez ya da teslim edilemezse, telefon yoksa ya da numara İSTEMİYORUM listesindeyse aynı bilgi e-postayla gider. Kart girilmiş ama ilk ücret henüz çekilmemişse ücretsiz ayda şablon `abonelik_ilk_cekim` gider ve ilk çekim günü yazılır (aynı e-posta yedeğiyle); ücretsiz ay dışında ilk çekimi bekleyene yalnız e-posta gider. Tutar aboneliğin iyzico'daki planından okunur; okunamazsa haber gitmez, 10 dakikada bir (20:55'e kadar) yeniden denenir. "Paketin yarın yenileniyor" push'u iPhone'a gitmez, Android'e gider; kayıt ve anlık olay aynıdır.

| Değişken | Açıklama |
|---|---|
| `IYZICO_ENABLED` | `true` değilse iyzico'ya hiçbir istek gitmez |
| `IYZICO_API_KEY`, `IYZICO_SECRET_KEY`, `IYZICO_MERCHANT_ID` | iyzico panelindeki anahtarlar ve üye iş yeri numarası |
| `IYZICO_BASE_URL` | Canlıda `https://api.iyzipay.com`. Canlı sunucu deneme (sandbox) adresiyle **açılmaz** |
| `IYZICO_PLAN_BASLANGIC_AYLIK`, `…_BASLANGIC_YILLIK`, `…_PRO_AYLIK`, `…_PRO_YILLIK` | iyzico panelinde açılan 4 fiyat planının referans kodu |

## Toplu duyuru ve müşteri bildirimleri (V34, 2 Oca 2027) — `/api/owner/announcements` (yalnız OWNER)

- `GET /api/owner/announcements/audience-preview` → `{ all, upcoming, overdue, regular }`: hedef kitle başına geçerli müşteri sayısı.
- `GET /api/owner/announcements` → işletmenin duyuruları (en yeni üstte; `totalRecipients`, `sentCount`, `skippedCount`, `pendingCount`).
- `POST /api/owner/announcements` (`201`) → `{ title, message, kind: HOLIDAY|HOURS|CAMPAIGN|GENERAL, audience: ALL|UPCOMING|OVERDUE|REGULAR|SHOWCASE_ONLY, showOnShowcase?, expiresInDays? }` → `{ summary, bookingUrl, recipients }`. `SHOWCASE_ONLY` dışında seçilen hedef kitleden tekil telefon listesi çıkarılır.
- `GET /api/owner/announcements/{id}` → `{ summary, bookingUrl, recipients }`.
- `PATCH /api/owner/announcements/{id}` → `{ title?, message?, kind?, showOnShowcase?, active?, expiresInDays?, clearExpiresAt? }`.
- `PATCH /api/owner/announcements/{id}/recipients/{recipientId}` → `{ status: PENDING|SENT|SKIPPED }`.
- `DELETE /api/owner/announcements/{id}` → `204`.
- **Halka açık yanıtlar:** `GET /api/public/businesses/{slug}` → `announcements` (en fazla 3 aktif, süresi dolmamış vitrin duyurusu); `GET /api/public/appointments/{token}` → `activeAnnouncement` (`PENDING`/`CONFIRMED` randevularda en güncel aktif duyuru).
- **Not (V33):** Değerlendirme uçları `REVIEWS_ENABLED=false` (varsayılan) ile rafa kaldırıldı; açmak için `REVIEWS_ENABLED=true`.
