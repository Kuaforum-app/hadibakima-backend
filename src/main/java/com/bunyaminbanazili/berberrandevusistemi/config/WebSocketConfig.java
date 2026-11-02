package com.bunyaminbanazili.berberrandevusistemi.config;

import com.bunyaminbanazili.berberrandevusistemi.live.LiveHub;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Mobil uygulama için anlık bağlantı: ws(s)://.../api/panel/ws
 * Yetki SecurityConfig'teki /api/panel/** kuralıyla (ROLE_STAFF, Bearer token) kontrol edilir.
 * Kimlik çerez değil başlıkla taşındığı için Origin kısıtı gerekmez (mobil uygulama Origin göndermeyebilir).
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final LiveHub hub;

    public WebSocketConfig(LiveHub hub) {
        this.hub = hub;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(hub, "/api/panel/ws").setAllowedOriginPatterns("*");
    }
}
