-- Müşteriye SMS: işletme bazında açılıp kapatılabilir; randevu hatırlatması bir kez gönderilir.
ALTER TABLE businesses ADD COLUMN sms_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE appointments ADD COLUMN customer_reminder_sent_at DATETIME(6);
