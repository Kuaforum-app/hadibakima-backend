-- Berberim — başlangıç şeması.
-- Şemayı artık Flyway yönetir: bu dosya bir kez çalışır ve DEĞİŞTİRİLMEZ.
-- Yeni değişiklikler V2__..., V3__... diye yeni dosyalarla eklenir.
-- MySQL 8 ve testlerdeki H2 (MySQL modu) ile uyumlu yazılmıştır.

CREATE TABLE businesses (
    id                   BIGINT        NOT NULL AUTO_INCREMENT,
    name                 VARCHAR(255)  NOT NULL,
    slug                 VARCHAR(80)   NOT NULL,
    phone_number         VARCHAR(255),
    address              VARCHAR(255),
    bio                  VARCHAR(2000),
    avatar_url           VARCHAR(500),
    cover_image_url      VARCHAR(500),
    cover_color          VARCHAR(255),
    instagram_url        VARCHAR(500),
    latitude             DOUBLE,
    longitude            DOUBLE,
    work_start_time      TIME          NOT NULL,
    work_end_time        TIME          NOT NULL,
    trial                BOOLEAN       NOT NULL,
    active               BOOLEAN       NOT NULL,
    published            BOOLEAN       NOT NULL,
    subscription_ends_at DATE,
    created_at           DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_business_slug UNIQUE (slug)
);

CREATE TABLE business_gallery (
    business_id BIGINT       NOT NULL,
    sort_index  INT          NOT NULL,
    url         VARCHAR(500),
    PRIMARY KEY (business_id, sort_index),
    CONSTRAINT fk_gallery_business FOREIGN KEY (business_id) REFERENCES businesses (id)
);

CREATE TABLE business_videos (
    business_id BIGINT       NOT NULL,
    sort_index  INT          NOT NULL,
    url         VARCHAR(500),
    PRIMARY KEY (business_id, sort_index),
    CONSTRAINT fk_videos_business FOREIGN KEY (business_id) REFERENCES businesses (id)
);

CREATE TABLE business_closed_days (
    business_id BIGINT NOT NULL,
    day_of_week INT    NOT NULL,
    PRIMARY KEY (business_id, day_of_week),
    CONSTRAINT fk_closed_business FOREIGN KEY (business_id) REFERENCES businesses (id)
);

CREATE TABLE saloon_services (
    id               BIGINT         NOT NULL AUTO_INCREMENT,
    business_id      BIGINT         NOT NULL,
    name             VARCHAR(120)   NOT NULL,
    description      VARCHAR(1000),
    price            DECIMAL(10, 2) NOT NULL,
    duration_minutes INT,
    active           BOOLEAN        NOT NULL,
    sort_order       INT            NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_service_business_name UNIQUE (business_id, name),
    CONSTRAINT fk_service_business FOREIGN KEY (business_id) REFERENCES businesses (id)
);

CREATE TABLE staff (
    id                     BIGINT        NOT NULL AUTO_INCREMENT,
    business_id            BIGINT        NOT NULL,
    full_name              VARCHAR(255)  NOT NULL,
    email                  VARCHAR(255)  NOT NULL,
    password               VARCHAR(255)  NOT NULL,
    phone_number           VARCHAR(255),
    role                   VARCHAR(20)   NOT NULL,
    title                  VARCHAR(255),
    bio                    VARCHAR(2000),
    avatar_url             VARCHAR(500),
    experience_years       INT,
    work_start_time        TIME,
    work_end_time          TIME,
    active                 BOOLEAN       NOT NULL,
    sort_order             INT           NOT NULL,
    email_verified_at      DATETIME(6),
    credentials_changed_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_staff_email UNIQUE (email),
    CONSTRAINT fk_staff_business FOREIGN KEY (business_id) REFERENCES businesses (id)
);

CREATE TABLE staff_certificates (
    staff_id    BIGINT       NOT NULL,
    sort_index  INT          NOT NULL,
    certificate VARCHAR(500),
    PRIMARY KEY (staff_id, sort_index),
    CONSTRAINT fk_cert_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
);

CREATE TABLE staff_portfolio (
    staff_id   BIGINT       NOT NULL,
    sort_index INT          NOT NULL,
    url        VARCHAR(500),
    PRIMARY KEY (staff_id, sort_index),
    CONSTRAINT fk_portfolio_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
);

CREATE TABLE staff_off_days (
    staff_id    BIGINT NOT NULL,
    day_of_week INT    NOT NULL,
    PRIMARY KEY (staff_id, day_of_week),
    CONSTRAINT fk_offday_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
);

CREATE TABLE staff_services (
    staff_id   BIGINT NOT NULL,
    service_id BIGINT NOT NULL,
    PRIMARY KEY (staff_id, service_id),
    CONSTRAINT fk_staffsvc_staff FOREIGN KEY (staff_id) REFERENCES staff (id),
    CONSTRAINT fk_staffsvc_service FOREIGN KEY (service_id) REFERENCES saloon_services (id)
);

CREATE TABLE appointments (
    id               BIGINT         NOT NULL AUTO_INCREMENT,
    business_id      BIGINT         NOT NULL,
    staff_id         BIGINT         NOT NULL,
    customer_name    VARCHAR(255)   NOT NULL,
    customer_phone   VARCHAR(20),
    start_time       DATETIME(6)    NOT NULL,
    end_time         DATETIME(6)    NOT NULL,
    duration_minutes INT            NOT NULL,
    total_price      DECIMAL(10, 2) NOT NULL,
    status           VARCHAR(20)    NOT NULL,
    source           VARCHAR(20)    NOT NULL,
    note             VARCHAR(1000),
    reject_reason    VARCHAR(300),
    manage_token     VARCHAR(64)    NOT NULL,
    created_at       DATETIME(6)    NOT NULL,
    reminder_sent_at DATETIME(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_appt_manage_token UNIQUE (manage_token),
    CONSTRAINT fk_appt_business FOREIGN KEY (business_id) REFERENCES businesses (id),
    CONSTRAINT fk_appt_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
);
CREATE INDEX idx_appt_staff_start ON appointments (staff_id, start_time);
CREATE INDEX idx_appt_business_start ON appointments (business_id, start_time);
CREATE INDEX idx_appt_business_phone ON appointments (business_id, customer_phone);
CREATE INDEX idx_appt_status_start ON appointments (status, start_time);

CREATE TABLE appointment_services (
    appointment_id BIGINT NOT NULL,
    service_id     BIGINT NOT NULL,
    PRIMARY KEY (appointment_id, service_id),
    CONSTRAINT fk_apptsvc_appt FOREIGN KEY (appointment_id) REFERENCES appointments (id),
    CONSTRAINT fk_apptsvc_service FOREIGN KEY (service_id) REFERENCES saloon_services (id)
);

CREATE TABLE time_blocks (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    staff_id   BIGINT       NOT NULL,
    start_time DATETIME(6)  NOT NULL,
    end_time   DATETIME(6)  NOT NULL,
    reason     VARCHAR(255),
    PRIMARY KEY (id),
    CONSTRAINT fk_block_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
);
CREATE INDEX idx_block_staff_start ON time_blocks (staff_id, start_time);

CREATE TABLE device_tokens (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    staff_id   BIGINT       NOT NULL,
    token      VARCHAR(255) NOT NULL,
    platform   VARCHAR(20),
    updated_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_device_token UNIQUE (token),
    CONSTRAINT fk_device_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
);
CREATE INDEX idx_device_staff ON device_tokens (staff_id);

CREATE TABLE account_codes (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    staff_id   BIGINT      NOT NULL,
    purpose    VARCHAR(20) NOT NULL,
    code_hash  VARCHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    attempts   INT         NOT NULL,
    used_at    DATETIME(6),
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_code_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
);
CREATE INDEX idx_code_staff_purpose ON account_codes (staff_id, purpose);
