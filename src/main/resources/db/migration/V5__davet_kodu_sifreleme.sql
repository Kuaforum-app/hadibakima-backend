-- Davet kodları artık düz metin tutulmaz.
--
-- Önce: staff_invites.code düz metin (6 karakter) idi; veritabanı yedeği sızan biri bekleyen kodları
-- okuyup işletmeye STAFF olarak katılabilirdi (yetki yükseltme).
-- Sonra: code_hash (SHA-256, arama/indeks) + code_enc (AES-256-GCM, sahip kodu tekrar paylaşabilsin diye).
-- Anahtar veritabanında değil: app.invite-key (verilmezse jwt.secret'tan türetilir).
--
-- NOT: Eski düz metin kodlar geri getirilemez ve zaten 7 gün ömürlü tek kullanımlıktı; bu yüzden
-- bu göç sırasında silinirler. Sahip bir tıkla yeni davet üretir.

DELETE FROM staff_invites;

ALTER TABLE staff_invites DROP CONSTRAINT uk_invite_code;
ALTER TABLE staff_invites DROP COLUMN code;

ALTER TABLE staff_invites ADD COLUMN code_hash VARCHAR(64) NOT NULL;
ALTER TABLE staff_invites ADD COLUMN code_enc  VARCHAR(200) NOT NULL;

ALTER TABLE staff_invites ADD CONSTRAINT uk_invite_code_hash UNIQUE (code_hash);
