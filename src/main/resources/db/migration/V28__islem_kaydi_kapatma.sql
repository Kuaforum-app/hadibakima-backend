-- 26 Aralik 2026: KART_FAZLA (elle iade gerekebilir) kaydi yonetici kapatana kadar panelde kalir; bos = acik.
ALTER TABLE admin_audit_log ADD COLUMN resolved_at TIMESTAMP;
ALTER TABLE admin_audit_log ADD COLUMN resolved_by VARCHAR(255);
