CREATE TABLE appointment_reviews (
    id                    BIGSERIAL    PRIMARY KEY,
    business_id           BIGINT       NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    appointment_id        BIGINT       NOT NULL UNIQUE REFERENCES appointments(id) ON DELETE CASCADE,
    staff_id              BIGINT       NULL,
    staff_name            VARCHAR(100) NULL,
    customer_display_name VARCHAR(80)  NOT NULL,
    service_summary       VARCHAR(200) NULL,
    rating                SMALLINT     NOT NULL CHECK (rating >= 1 AND rating <= 5),
    comment               VARCHAR(500) NULL,
    owner_reply           VARCHAR(500) NULL,
    owner_replied_at      TIMESTAMP    NULL,
    created_at            TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_appointment_reviews_biz_created
    ON appointment_reviews (business_id, created_at DESC, id DESC);
