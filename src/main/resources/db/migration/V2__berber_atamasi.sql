-- "Fark etmez" seçilen isteklerde berberi işletme sahibi onaylarken atar.
-- staff_assigned = false iken istek geçici olarak sahibin üzerinde durur; çalışanlar görmez.
ALTER TABLE appointments ADD COLUMN staff_assigned BOOLEAN NOT NULL DEFAULT TRUE;
