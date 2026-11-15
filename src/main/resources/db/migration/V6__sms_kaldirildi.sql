-- Müşteriye SMS tamamen kaldırıldı (15 Kasım 2026, kullanıcı kararı). V3'te eklenen sütunlar düşürülür.
ALTER TABLE businesses DROP COLUMN sms_enabled;
ALTER TABLE appointments DROP COLUMN customer_reminder_sent_at;
