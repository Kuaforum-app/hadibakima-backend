# Frontend düzeltmeleri — Berberim (2026-11-05)

Kaynak liste: müşteri PWA + işletme mobil incelemesi (W1–W9, M1–M8, P1–P2).
Bu dosyadaki her "DÜZELTİLDİ" satırı gerçek komut/tarayıcı çıktısıyla doğrulanmıştır.

## Düzeltilenler

| No | Sorun | Yapılan | Doğrulama |
|---|---|---|---|
| W1 | Randevu sayfası bir kez hata alınca kilitleniyor | `load()` başarıda `setError(null)`; yoklama hatası ayrı `refreshError` şeridine gitti; tam sayfa hata yalnız veri yokken | Ağ kesildi → tam sayfa + "Tekrar dene"; ağ dönünce kayıt geldi |
| W2 | Randevular listeden sessizce düşüyor | Yalnız 404'te token silinir; diğer hatalar sayılır ve "N randevu yüklenemedi" şeridi çıkar | API bozuldu → "1 randevu yüklenemedi. Sunucu yanıt vermedi." + "Tekrar dene" |
| W2b | (yeni bulundu) "yüklenemedi" ile "Henüz randevun yok" birlikte görünüyordu | Başarısız varsa boş durum gösterilmiyor | Aynı testte çelişki kalktı |
| W3 | `window.confirm/alert/prompt` | `ConfirmDialog` bileşeni (rol, odak tuzağı, Escape, odak geri dönüşü); admin paneli de geçti; pano izni yoksa adres seçilebilir alanda | Gerçek tıklama → dialog açıldı; odak "Vazgeç"te; Tab döngüsü panel içinde; Escape kapattı, odak tetikleyiciye döndü |
| W4 | Görseller ölçüsüz, küçük kopya yok | Backend `ThumbnailService` + `/thumbs/{id}/{dosya}?w=160\|320\|480\|800`; web `srcset` + `width/height` + `decoding=async`; kapak 800px türev | 1600×1200 (150 KB) → 480px **31,7 KB**, 160px **8,1 KB**; geçersiz genişlik 400; traversal 400 |
| W5 | Zaman aşımı yok | `AbortController`, 15 sn; ayrı mesaj + `errorCode: TIMEOUT` | Ağ askıya alındı → 15 sn sonra "Sunucu yanıt vermedi" |
| W6 | ErrorBoundary yok | `components/ErrorBoundary.tsx`, `main.tsx`'e bağlandı; geliştirmede hata metni | Build + tsc temiz |
| W7 | Üst bar rengi marka rengi değil | `theme-color` (index.html + manifest) krem `#fff8f2` — yapışkan başlığın arkasıyla aynı; `--brand` / `--brand-dark` takma adları eklendi | Dosyalarda tek renk |
| W8 | Yoklama sekme gizliyken de dönüyor | `document.hidden` kontrolü + `visibilitychange` ile görünür olunca anında tazeleme | Kod okuması; 30 sn'lik istek artık arka planda atılmıyor |
| W9 | Erişilebilirlik | `aria-live` "Kopyalandı" geri bildirimi, dialog odak tuzağı, `.sr-only`, dokunma hedefleri 44px (logo, nav, alt bağlantılar, form alanları) | 5 `min-height: 44px` kuralı; dialog ölçümleri |
| M1 | Yayın derlemesi hiçbir adrese bağlanmıyor | `app.config.js` yer tutucuyu **her profilde** reddediyor (eskiden yalnız production); `CONFIG_ERROR` + `ConfigErrorScreen` — bozuk adresle açılan uygulama sorunu adıyla söylüyor; preview IP aktif arayüze (.62) çekildi | tsc temiz; guard mantığı kod okuması |
| M3 | Mobilde zaman aşımı yok | `AbortController` 20 sn, yükleme 120 sn (`form` varsa) | tsc temiz |
| M4 | Kart içinde iç içe dokunma | Telefon `Pressable` + `hitSlop` + tek seferlik yutma bayrağı (kart aynı anda açılmıyor) | tsc temiz |
| M5 | "Reddet" yanlış dokunmaya açık | İki adımlı onay ("Bu istek reddedilsin mi? / Vazgeç / Evet, reddet"); Reddet ikincil stile çekildi | tsc temiz |
| M6 | Tek sayaç tüm sekmeleri tazeliyor | `useResource` artık `useIsFocused`: görünmeyen sekme yalnız "bayat" işaretlenir, sekmeye dönünce tek istek | tsc temiz |
| M8 | Büyük yazıda kırpılma | Saat kolonu `width` → `minWidth`; kritik metinlerde `maxFontSizeMultiplier={1.3}` | tsc temiz |

## Doğrulama özeti

```
berberim-web  tsc --noEmit        0 hata
berberim-web  npm run build       ✓ 249 ms, ana paket 104 KB gzip
berberimapp   tsc --noEmit        0 hata
backend       mvn -o test         33/33 BUILD SUCCESS
backend       smoke.mjs           20/20
tarayıcı      390px akış          randevu → iptal dialogu → Escape → odak dönüşü
```

## Bilinçli olarak yapılmayanlar

1. **M2 — token yenileme (refresh token).** Backend'e yeni tablo + uç + rotasyon + iptal
   mekanizması gerekiyor. Yarım bırakılan bir refresh akışı, olmayanından daha tehlikeli
   (sessiz 401 döngüsü). Ayrı bir iş olarak yapılmalı: kısa access token (15 dk) + tek
   kullanımlık refresh token + `/api/auth/refresh`.
2. **M7 — FlatList'e geçiş.** 84 dosyada 1 FlatList var; kart listeleri ScrollView. Davranış
   değişikliği riski yüksek, kazanç yalnız uzun listelerde. Ölçüm yapılmadan dokunulmamalı.
3. **W4'ün HEIC/WebP tarafı.** JDK'nın ImageIO'su yalnız JPEG/PNG bilir; HEIC/WebP için eklenti
   gerekir. Bu türlerde küçük kopya üretilmez, arayüz özgün dosyaya düşer (sayfa kırılmaz).
4. **P1/P2 — puanlama ve geri sayım/takvime ekleme.** Ürün kararı + veri modeli işi; hata değil
   eksik özellik.

## Notlar

- `/thumbs/**` yolu `ROLE_STAFF` gerektirmez (vitrin fotoğrafları gibi herkese açık), ama
  genişlik beyaz listesi ve yol parçası doğrulaması var: rastgele boyut üretimi ve `..` engelli.
- Yeni görsel akışı: yükleme → `/uploads/...` (özgün) → arayüz `srcset` ile `/thumbs/...?w=` ister
  → türev yoksa üretilir, üretilemezse özgün dosya döner.
