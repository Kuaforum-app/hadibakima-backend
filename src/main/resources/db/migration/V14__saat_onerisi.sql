-- 30 Kasim 2026: saat degisikligi = musteriye oneri. Isletme onayli randevunun saatini degistirince saat hemen
-- degismez; oneri burada tutulur, musteri randevu linkinden kabul/ret eder. Hepsi null = bekleyen oneri yok.
ALTER TABLE appointments ADD COLUMN proposed_start_time TIMESTAMP;
ALTER TABLE appointments ADD COLUMN proposed_end_time TIMESTAMP;
ALTER TABLE appointments ADD COLUMN proposed_staff_id BIGINT;
ALTER TABLE appointments ADD COLUMN proposed_at TIMESTAMP;
ALTER TABLE appointments ADD COLUMN proposal_expires_at TIMESTAMP;
ALTER TABLE appointments ADD CONSTRAINT fk_appt_proposed_staff FOREIGN KEY (proposed_staff_id) REFERENCES staff(id);
CREATE INDEX idx_appt_proposed_staff ON appointments(proposed_staff_id, proposed_start_time);
