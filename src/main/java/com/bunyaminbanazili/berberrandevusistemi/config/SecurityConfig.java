package com.bunyaminbanazili.berberrandevusistemi.config;

import com.bunyaminbanazili.berberrandevusistemi.security.JwtAuthenticationEntryPoint;
import com.bunyaminbanazili.berberrandevusistemi.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final JwtAuthenticationEntryPoint entryPoint;
    private final AppProperties props;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          JwtAuthenticationEntryPoint entryPoint,
                          AppProperties props) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.entryPoint = entryPoint;
        this.props = props;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e.authenticationEntryPoint(entryPoint).accessDeniedHandler(entryPoint))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/uploads/**").permitAll()
                        // Yüklenen fotoğrafların küçük kopyaları (işletme vitrini ile aynı görünürlük).
                        // HEAD de açık: tarayıcı/izleyici ve bağlantı önizleyicileri boyut sorgusu için
                        // HEAD atar; yalnız GET'e izin vermek onlara 401 döndürüyordu (uploads ile tutarsız).
                        .requestMatchers(HttpMethod.GET, "/thumbs/**").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/thumbs/**").permitAll()
                        // Müşteri PWA'sı (hesapsız)
                        .requestMatchers("/api/public/**").permitAll()
                        // Link önizlemesi (WhatsApp vb. botlar için işletme sayfası)
                        .requestMatchers(HttpMethod.GET, "/paylas/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/register-business",
                                "/api/auth/forgot-password", "/api/auth/verify-reset-code", "/api/auth/reset-password", "/api/auth/join",
                                "/api/auth/refresh", "/api/auth/logout", "/api/auth/social", "/api/auth/social/register").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/invites/*").permitAll()
                        .requestMatchers("/api/auth/**").authenticated()
                        // Platform yöneticisi
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        // İşletme sahibi
                        .requestMatchers("/api/owner/**").hasRole("OWNER")
                        // Her berber (sahip dahil)
                        .requestMatchers("/api/panel/**").hasRole("STAFF")
                        .anyRequest().denyAll())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(props.corsAllowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // iyzico tarayıcıyı buraya kendi adresinden POST ile döndürür; önce eşleşen kayıt geçerlidir.
        CorsConfiguration callback = new CorsConfiguration();
        callback.setAllowedOrigins(List.of("*"));
        callback.setAllowedMethods(List.of("POST"));
        source.registerCorsConfiguration("/api/public/iyzico/callback", callback);
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService userDetailsService, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(encoder);
        // Durum kontrolleri şifre doğrulandıktan SONRA (yanlış şifrede her zaman aynı mesaj)
        provider.setPreAuthenticationChecks(u -> { });
        provider.setPostAuthenticationChecks(u -> {
            if (!u.isAccountNonLocked()) throw new org.springframework.security.authentication.LockedException("Hesap kilitli");
            if (!u.isEnabled()) throw new org.springframework.security.authentication.DisabledException("Hesap pasif");
            if (!u.isAccountNonExpired()) throw new org.springframework.security.authentication.AccountExpiredException("Hesap süresi dolmuş");
        });
        return new ProviderManager(provider);
    }
}
