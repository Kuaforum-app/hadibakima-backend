-- Google / Apple ile giriş (16 Kasım 2026, kullanıcı kararı): sağlayıcı hesabının kalıcı kimliği.
ALTER TABLE staff ADD COLUMN google_subject VARCHAR(255);
ALTER TABLE staff ADD COLUMN apple_subject VARCHAR(255);
ALTER TABLE staff ADD CONSTRAINT uk_staff_google_subject UNIQUE (google_subject);
ALTER TABLE staff ADD CONSTRAINT uk_staff_apple_subject UNIQUE (apple_subject);
