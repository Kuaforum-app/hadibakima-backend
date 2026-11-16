package com.bunyaminbanazili.berberrandevusistemi.response;

/**
 * Google / Apple ile giriş yanıtı. Hesap varsa {@code session} dolu döner (normal giriş yanıtı).
 * Yoksa {@code registrationRequired=true}: uygulama işletme adı ve telefonu sorup
 * {@code POST /api/auth/social/register} çağırır; {@code email} ve {@code fullName} formu doldurmak içindir.
 */
public record SocialAuthResponse(boolean registrationRequired, AuthResponse session, String email, String fullName) {
}
