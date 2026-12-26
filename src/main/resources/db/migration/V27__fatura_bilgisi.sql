-- 26 Aralik 2026: kartla abonelikte fatura bilgisi (sahis ya da sirket). Isletme basina tek satir.
-- TC kimlik no tutulmaz; yalniz fatura icin gerekli bilgiler saklanir.
CREATE TABLE invoice_profiles (
    business_id BIGINT PRIMARY KEY,
    type VARCHAR(10) NOT NULL,
    first_name VARCHAR(50) NOT NULL,
    last_name VARCHAR(50) NOT NULL,
    company_title VARCHAR(200),
    tax_number VARCHAR(10),
    tax_office VARCHAR(100),
    phone VARCHAR(20) NOT NULL,
    address VARCHAR(300) NOT NULL,
    city VARCHAR(50) NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_invoice_profiles_business FOREIGN KEY (business_id) REFERENCES businesses (id) ON DELETE CASCADE
);
