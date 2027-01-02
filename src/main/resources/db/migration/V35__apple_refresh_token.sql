-- Apple ile Giriş (Sign in with Apple) hesap silme jeton iptali (App Store 5.1.1(v)) için yenileme jetonu.
ALTER TABLE staff ADD COLUMN apple_refresh_token VARCHAR(512);
