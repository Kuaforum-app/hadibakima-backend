-- 28 Kasım 2026, kullanıcı kararı: kombo hizmet içindeki hizmetler
-- Kombo hizmetin içindeki hizmet kimliklerini tutar (aynı işletmeden olmalı)

CREATE TABLE service_includes (
    service_id BIGINT NOT NULL REFERENCES saloon_services(id) ON DELETE CASCADE,
    included_service_id BIGINT NOT NULL REFERENCES saloon_services(id) ON DELETE CASCADE,
    PRIMARY KEY (service_id, included_service_id)
);
