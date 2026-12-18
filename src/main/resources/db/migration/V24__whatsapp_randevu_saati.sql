-- 18 Aralik 2026: mesaj kaydina randevunun o anki baslangic saati. Randevu tasininca yeni saat icin mesajlar yeniden gidebilsin.
ALTER TABLE customer_messages ADD COLUMN appointment_start TIMESTAMP;
ALTER TABLE customer_messages DROP CONSTRAINT uk_customer_messages_appt_type;
ALTER TABLE customer_messages ADD CONSTRAINT uk_customer_messages_appt_type_start UNIQUE (appointment_id, type, appointment_start);
