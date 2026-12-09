-- İki paket kaldı: BASLANGIC ve PRO (sınırsız personel). PREMIUM olanlar PRO'ya geçer.
UPDATE businesses SET plan = 'PRO' WHERE plan = 'PREMIUM';
ALTER TABLE businesses ALTER COLUMN plan SET DEFAULT 'PRO';
