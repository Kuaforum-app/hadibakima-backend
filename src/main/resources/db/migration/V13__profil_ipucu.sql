-- Profil tamamlama kartı kapatma zamanı (null = kart açık).
ALTER TABLE businesses ADD COLUMN profile_hint_dismissed_at TIMESTAMP;
