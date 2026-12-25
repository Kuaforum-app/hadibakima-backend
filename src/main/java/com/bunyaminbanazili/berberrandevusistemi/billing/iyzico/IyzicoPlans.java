package com.bunyaminbanazili.berberrandevusistemi.billing.iyzico;

import com.bunyaminbanazili.berberrandevusistemi.enums.BillingPeriod;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * iyzico fiyat planı referans kodları (panelden oluşturulur).
 *
 * @param baslangicAylik  Başlangıç paketi aylık plan kodu
 * @param baslangicYillik Başlangıç paketi yıllık plan kodu
 * @param proAylik        Pro paketi aylık plan kodu
 * @param proYillik       Pro paketi yıllık plan kodu
 */
@ConfigurationProperties(prefix = "app.iyzico.plans")
public record IyzicoPlans(String baslangicAylik, String baslangicYillik,
                          String proAylik, String proYillik) {

    /** Paket ve periyoda karşılık gelen plan kodunu döner. */
    public String ref(SubscriptionPlan plan, BillingPeriod period) {
        if (plan == SubscriptionPlan.BASLANGIC) {
            return period == BillingPeriod.AYLIK ? baslangicAylik : baslangicYillik;
        }
        return period == BillingPeriod.AYLIK ? proAylik : proYillik;
    }

    /** Dört plan kodunun hepsi dolu mu? */
    public boolean complete() {
        return notBlank(baslangicAylik) && notBlank(baslangicYillik)
                && notBlank(proAylik) && notBlank(proYillik);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
