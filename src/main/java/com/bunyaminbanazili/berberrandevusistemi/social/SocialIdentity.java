package com.bunyaminbanazili.berberrandevusistemi.social;

/** Sağlayıcının imzaladığı kimlik jetonundan doğrulanmış bilgiler. E-posta sağlayıcıda doğrulanmıştır. */
public record SocialIdentity(SocialProvider provider, String subject, String email, String name) {
}
