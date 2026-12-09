-- Kademeli abonelik paketleri: işletmeye plan kolonu eklenir.
-- Mevcut işletmeler PREMIUM olarak işaretlenir; yeni kayıtlar uygulama tarafında atanır.
ALTER TABLE businesses ADD COLUMN plan VARCHAR(20) NOT NULL DEFAULT 'PREMIUM';
