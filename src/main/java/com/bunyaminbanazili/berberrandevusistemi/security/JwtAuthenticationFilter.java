package com.bunyaminbanazili.berberrandevusistemi.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * "Authorization: Bearer xxx" başlığını okur. Token geçersiz/süresi dolmuşsa kullanıcıyı
 * kimliksiz bırakır; korumalı bir adrese gidiliyorsa JwtAuthenticationEntryPoint 401 döner.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;
    private final UserDetailsService userDetailsService;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider, UserDetailsService userDetailsService) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            jwtTokenProvider.parse(header.substring(7)).ifPresent(info -> {
                try {
                    UserDetails user = userDetailsService.loadUserByUsername(info.username());
                    // Pasife alınan kullanıcı eski token'ıyla devam edemesin
                    if (user.isEnabled() && !revoked(user, info)) {
                        // Silinen hesabın jetonu, aynı e-posta ile açılan yeni hesapta geçerli olmasın
                        if (user instanceof CustomUserDetails c && JwtTokenProvider.baskaHesabin(info, c)) {
                            // kimliksiz devam et (auth KURMA)
                        } else {
                            var auth = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
                            auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                            SecurityContextHolder.getContext().setAuthentication(auth);
                        }
                    }
                } catch (UsernameNotFoundException ignored) {
                    // Silinmiş kullanıcı: kimliksiz devam
                }
            });
        }
        filterChain.doFilter(request, response);
    }

    /** Şifre sıfırlandıysa ondan önce verilmiş token'lar (örn. kaybolan telefondaki oturum) geçersizdir. */
    private static boolean revoked(UserDetails user, JwtTokenProvider.TokenInfo info) {
        if (!(user instanceof CustomUserDetails c)) return false;
        return JwtTokenProvider.iptalEdilmis(info.issuedAt(), c.getTokensValidAfter());
    }
}
