CREATE TABLE session_packages (
    id BIGSERIAL PRIMARY KEY,
    business_id BIGINT NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    customer_phone VARCHAR(20) NOT NULL,
    customer_name VARCHAR(120) NOT NULL,
    title VARCHAR(140) NOT NULL,
    service_id BIGINT REFERENCES saloon_services(id) ON DELETE SET NULL,
    total_sessions INTEGER NOT NULL,
    completed_sessions INTEGER NOT NULL DEFAULT 0,
    total_price NUMERIC(10, 2),
    paid_amount NUMERIC(10, 2),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    expires_on DATE,
    note VARCHAR(500),
    created_by_staff_id BIGINT REFERENCES staff(id) ON DELETE SET NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_session_packages_business_status ON session_packages(business_id, status);
CREATE INDEX idx_session_packages_business_phone ON session_packages(business_id, customer_phone);

CREATE TABLE session_package_usages (
    id BIGSERIAL PRIMARY KEY,
    package_id BIGINT NOT NULL REFERENCES session_packages(id) ON DELETE CASCADE,
    business_id BIGINT NOT NULL REFERENCES businesses(id) ON DELETE CASCADE,
    session_number INTEGER NOT NULL,
    used_at TIMESTAMP NOT NULL,
    staff_id BIGINT REFERENCES staff(id) ON DELETE SET NULL,
    staff_name VARCHAR(120),
    appointment_id BIGINT REFERENCES appointments(id) ON DELETE SET NULL,
    note VARCHAR(300)
);

CREATE INDEX idx_session_package_usages_package ON session_package_usages(package_id, used_at);
