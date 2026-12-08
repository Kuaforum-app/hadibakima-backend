-- Bileşik yabancı anahtar sayesinde başka işletmenin hizmeti veritabanı düzeyinde bağlanamaz.
ALTER TABLE saloon_services ADD CONSTRAINT uk_service_id_business UNIQUE (id, business_id);

CREATE TABLE media_tags (
    business_id BIGINT NOT NULL,
    url VARCHAR(500) NOT NULL,
    service_id BIGINT,
    caption VARCHAR(80),
    updated_at TIMESTAMP NOT NULL,
    PRIMARY KEY (business_id, url),
    CONSTRAINT fk_mediatag_business FOREIGN KEY (business_id) REFERENCES businesses (id),
    CONSTRAINT fk_mediatag_service FOREIGN KEY (service_id, business_id) REFERENCES saloon_services (id, business_id),
    CONSTRAINT ck_mediatag_nonempty CHECK (service_id IS NOT NULL OR caption IS NOT NULL),
    CONSTRAINT ck_mediatag_caption CHECK (caption IS NULL OR length(btrim(caption)) BETWEEN 1 AND 80)
);
