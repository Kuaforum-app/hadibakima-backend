# Orkestra

Claude **şef ve test katmanıdır**. DeepSeek ve GLM ise ucuz işçilerdir. Claude işi böler, her parçayı uygun modele net bir görev olarak yazar. Modelin çıktısını test eder; hata varsa geri bildirimle aynı modele geri gönderir. Doğru olanı projeye alır.

## Kurulum (bir kez)

1. Masaüstündeki `api` metin dosyasında EVREN anahtarın (`evren_llm_…`) olsun. Etiket koymak en sağlamı, örneğin `glm: evren_llm_...`.
2. `tools\orkestra.bat` dosyasına çift tıkla. İlk seferde kurulum yapar; sonra kurulumu yenilemek için `tools\orkestra.bat kur` komutunu kullan.
   - Anahtarları `%USERPROFILE%\.orkestra\` klasörüne kaydeder. Bu klasör proje dışındadır ve git'e girmez. Anahtarlar ekrana sadece maskeli yazılır.
   - Her model için çalışan sürümü dener ve seçer.

## Günlük akış

| Adım | Kim | Ne |
|---|---|---|
| 1 | Sen → Claude | "Şu özelliği yapalım" |
| 2 | Claude | İşi böler, `gorevler/G-xxx.json` dosyalarını yazar |
| 3 | Sen | `tools\orkestra.bat calistir` (birkaç dakika) |
| 4 | Sen → Claude | "orkestra bitti" |
| 5 | Claude | Sonuçları test eder → onaylar ve projeye alır **ya da** geri bildirimle `tekrar`a çevirir |
| 6 | | 2 deneme sonunda hâlâ olmuyorsa işi Claude kendisi yapar |

`tools\orkestra.bat durum` komutu görevlerin durumunu ve toplam harcamayı gösterir.

## Kim ne yapar

Modeller **EVREN** üzerinden çalışıyor: Savunma Sanayii Başkanlığı'nın platformu, adresi `evren-llmapi.ssyz.org.tr`. Veriler Türkiye'deki sunucularda işleniyor. Ücretsiz dönemin bitiş tarihini ve günlük token kotasını EVREN panelinden kontrol et.

| Kısa ad | Model | Verilen işler |
|---|---|---|
| `ds-flash` | DeepSeek V4.1 Flash | Hızlı, toplu ve kalıp işler: testler, metinler, SQL, dokümantasyon. Sınırlara her zaman uymayabilir, çıktısı mutlaka test edilir |
| `ds-pro` | DeepSeek V4 Pro (yoksa V4.1 Flash) | Mantık ağırlıklı işler |
| `glm` | GLM-5.3 | Amiral model: zor mantık, React ve React Native ekranları, çok dosyalı özellikler. Daha yavaş |
| `glm-flash` | Qwen 3.8 Flash | En hızlısı: taslak, kısa metin, sınıflandırma |
| `uzun` | MiMo v2.6 Pro | 1M token bağlam: çok dosyayı birlikte analiz |
| **Claude** | — | Planlama, görev yazma, test, inceleme. Kod yazmaz |

Resmi DeepSeek ya da Z.ai anahtarı alırsan `modeller.json` içinde ilgili modelin `saglayici` alanını değiştirmen yeterli.

## Güvenlik kuralları

- Modeller projeye doğrudan yazamaz. Çıktılar `sonuclar/<id>/deneme-N/dosyalar/` altına düşer.
- Görevde istenmeyen bir dosya ya da repo dışına çıkan bir yol gelirse reddedilir.
- Modellere sadece görevde listelenen bağlam dosyaları gönderilir. `.env` dosyaları, anahtarlar ve müşteri verisi asla bağlama eklenmez.
- `sonuclar/` git'e girmez.

## Görev dosyası

```json
{
  "id": "G-012",
  "baslik": "Hizmet şablonları",
  "model": "glm",
  "durum": "bekliyor",
  "once": ["G-011"],
  "aciklama": "Ne yapılacağı, net ve kısa.",
  "baglam": ["app:src/views/onboarding/SetupScreen.tsx"],
  "cikti": ["app:src/core/serviceTemplates.ts"],
  "kurallar": ["Yeni bağımlılık yok"],
  "kabul": ["tsc hatasız", "8 işletme türü için şablon var"],
  "geri_bildirim": []
}
```

`durum` alanı şu sırayla ilerler: `bekliyor` → `incelemede` / `sorunlu` / `hata` → (Claude) `onaylandi` veya `tekrar` (geri bildirimle).
