CREATE TABLE cash_entries (
    id             BIGSERIAL PRIMARY KEY,
    business_id    BIGINT         NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    staff_id       BIGINT         NULL,
    staff_name     VARCHAR(100)   NULL,
    entry_type     VARCHAR(16)    NOT NULL,
    category       VARCHAR(32)    NOT NULL,
    payment_method VARCHAR(16)    NOT NULL,
    amount         NUMERIC(10, 2) NOT NULL,
    entry_date     DATE           NOT NULL,
    description    VARCHAR(240)   NULL,
    created_at     TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_cash_entries_biz_date
    ON cash_entries (business_id, entry_date DESC, id DESC);
