-- Çalışan daveti: sahip kod üretir, berber uygulamada kodla kendi hesabını açar ve işletmeye bağlanır.
-- Kod tek kullanımlık ve süreli; sahip bekleyen kodu tekrar paylaşabilsin diye düz metin tutulur.
CREATE TABLE staff_invites (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    business_id BIGINT      NOT NULL,
    code        VARCHAR(12) NOT NULL,
    full_name   VARCHAR(80),
    created_at  DATETIME(6) NOT NULL,
    expires_at  DATETIME(6) NOT NULL,
    used_at     DATETIME(6),
    used_by_id  BIGINT,
    canceled_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_invite_code UNIQUE (code),
    CONSTRAINT fk_invite_business FOREIGN KEY (business_id) REFERENCES businesses (id),
    CONSTRAINT fk_invite_used_by FOREIGN KEY (used_by_id) REFERENCES staff (id)
);
CREATE INDEX idx_invite_business ON staff_invites (business_id);
