package com.bunyaminbanazili.berberrandevusistemi.social;

import java.security.PublicKey;
import java.util.Optional;

/** Sağlayıcının jeton imzalama anahtarları (JWKS). Testlerde yerel anahtarla değiştirilir. */
public interface JwksKeySource {
    Optional<PublicKey> key(SocialProvider provider, String keyId);
}
