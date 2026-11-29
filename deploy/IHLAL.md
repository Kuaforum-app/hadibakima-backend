# Kişisel veri ihlali müdahale prosedürü

Taslak (29 Kasım 2026). Hukuki tavsiye değildir; bir KVKK avukatına onaylatın.

**İhlal:** kişisel verinin yetkisiz kişilerce görülmesi, kopyalanması, değiştirilmesi, silinmesi ya da kaybolması. Örnekler: sunucuya yabancı giriş, `.env` ya da yedek dosyasının sızması, yönetici şifresinin çalınması, başka işletmenin verisini gösteren bir hata, kaybolan bilgisayar ya da telefon.

## Sorumlu

| Görev | Kim | İletişim |
|---|---|---|
| İhlal sorumlusu (karar verir, bildirimi yapar) | Bünyamin Banazılı | bunyamin.banazili@ereglisistek.com.tr |
| Teknik müdahale | Bünyamin Banazılı (+ Claude Code) | |
| Hukuki danışman | _(doldurulacak)_ | |

## Kimin verisi, kim bildirir

- **İşletme hesapları** (sahip, çalışan: ad, e-posta, telefon): veri sorumlusu HadiBakıma'dır. Kurul'a bildirimi biz yaparız.
- **Müşteri bilgileri** (randevu alanların adı, telefonu, notu): müşterinin verisini işleyen işletmedir. HadiBakıma bu veride büyük ihtimalle **veri işleyen** konumundadır. Bu durumda ilgili işletmelere **gecikmeden** haber verilir; Kurul'a bildirimi onlar yapar. Rolleri avukatla netleştirin.

## Saat 0: fark edince (ilk 1 saat)

1. **Saati not et.** 72 saatlik süre ihlalin *öğrenildiği* andan başlar.
2. **Kanıtı koru:** logları sunucudan al, hiçbir şeyi silme.
   ```bash
   cd ~/hadibakima-backend/deploy
   mkdir -p ~/ihlal-$(date +%F) && docker compose logs --no-color > ~/ihlal-$(date +%F)/loglar.txt
   sudo last -F > ~/ihlal-$(date +%F)/girisler.txt
   ```
3. **Sızıntıyı durdur:** sebebe göre şunlardan uygun olanlar.
   - Hesap ya da oturum çalındıysa: `.env` içinde `JWT_SECRET`'ı yenile (`openssl rand -base64 48`). Bu, herkesin oturumunu kapatır. `ADMIN_PASSWORD`'ü değiştir, sonra `docker compose up -d`.
   - Veritabanı şifresi sızdıysa: yeni şifreyi önce veritabanında, sonra `.env`'de değiştir.
     ```bash
     docker compose exec db psql -U hadibakima -d hadibakima -c "ALTER USER hadibakima PASSWORD 'YENI_SIFRE';"
     ```
   - SMTP şifresi sızdıysa: e-posta şifresini e-posta sağlayıcısında değiştir, `.env`'ye yaz.
   - Sunucuya yabancı giriş varsa: Oracle panelinde Security List'ten 22 numaralı portu yalnız kendi IP'ne aç. GitHub deploy key'lerini (`gh repo deploy-key list`) ve Oracle API anahtarını sil, yenilerini üret.
   - Kod hatası başka işletmenin verisini gösteriyorsa: ilgili ucu kapat ya da önceki sürüme dön (`git checkout <eski commit>` + `docker compose up -d --build`).
4. Mümkünse **yedek al** (`./yedekle.sh`). Sonradan "ne değişti" diye bakmak için gerekir.

## Saat 1–24: kapsamı çıkar

İhlal kaydına (aşağıda) şunları yaz:
- Ne oldu, nasıl fark edildi, ne zaman başladı, ne zaman fark edildi?
- Hangi veriler etkilendi (ad, telefon, e-posta, randevu notu, şifre özeti…)?
- Kaç kişi, hangi işletmeler?
- Sonuçları ne olabilir? Örnek: telefonla dolandırıcılık riski.
- Alınan önlemler.

## 72 saat içinde: bildir

- **Kurul'a:** KVKK internet sitesindeki "Kişisel Veri İhlal Bildirim Formu" ile. Bilgilerin hepsi henüz hazır değilse elde olanla bildir, kalanını sonra tamamla. 72 saati aşarsan gecikmenin sebebini de yaz.
- **Etkilenen kişilere:** makul en kısa sürede, anlaşılır dille. Ne oldu, hangi verileri etkilendi, ne yapmaları gerekiyor (ör. "şüpheli aramalara dikkat"), sana nasıl ulaşabilirler.
- **İşletmelere** (müşteri verisi etkilendiyse): hemen. Hangi müşterilerin etkilendiğini liste olarak ver.

## Sonra

- Kök nedeni düzelt, test ekle, `guvenlik-denetimi` notuna ders olarak yaz.
- Bu prosedürde eksik çıkanı güncelle.

## İhlal kaydı

Her olay için bir satır. İhlal olmasa da şüpheli durumlar yazılır.

| Tarih (öğrenme) | Ne oldu | Etkilenen veri / kişi sayısı | Önlem | Kurul bildirimi | Kişilere bildirim |
|---|---|---|---|---|---|
| | | | | | |
