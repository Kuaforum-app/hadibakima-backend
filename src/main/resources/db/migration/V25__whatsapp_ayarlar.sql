-- 18 Aralik 2026: WhatsApp ayarlari. Isletme kapatabilir, musteri randevuda ya da mesajdan istemedigini soyleyebilir.
ALTER TABLE businesses ADD COLUMN whatsapp_enabled BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE appointments ADD COLUMN whatsapp_opt_out BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE appointments ADD COLUMN customer_reply VARCHAR(20);
ALTER TABLE appointments ADD COLUMN customer_reply_for TIMESTAMP;
-- Mesaj istemeyen numaralar (tum isletmeler icin; gonderen tek HadiBakima numarasi). Numara PhoneUtil bicimindedir.
CREATE TABLE whatsapp_opt_outs (
    phone VARCHAR(20) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    PRIMARY KEY (phone)
);
