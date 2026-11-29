-- Onaylı randevudan 2 saat önce personele hatırlatma bildirimi.
-- staff_reminder_for: hatırlatmanın gönderildiği randevu saati; saat değişirse (taşıma) yeniden gönderilir.
-- customer_reminded_at: işletmenin müşteriye (WhatsApp ile) hatırlattığını işaretlediği an.
ALTER TABLE appointments ADD COLUMN staff_reminder_for TIMESTAMP;
ALTER TABLE appointments ADD COLUMN customer_reminded_at TIMESTAMP;
