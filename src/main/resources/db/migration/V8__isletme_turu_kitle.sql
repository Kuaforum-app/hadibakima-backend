-- İşletme türü ve kitlesi (16 Kasım 2026, kullanıcı kararı): web işletme listesinde
-- "Kuaför / Güzellik salonu / Masaj ve spa" ve "Kadın / Erkek" filtreleri. Eski kayıtlarda boş kalır.
ALTER TABLE businesses ADD COLUMN category VARCHAR(20);
ALTER TABLE businesses ADD COLUMN audience VARCHAR(10);
