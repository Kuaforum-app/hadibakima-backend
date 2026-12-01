package com.bunyaminbanazili.berberrandevusistemi.live;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mobil uygulamanın açık bağlantıları (/api/panel/ws). Kimlik, bağlantı kurulurken
 * normal JWT filtresinden geçer (Authorization: Bearer ...), burada sadece oturum tutulur.
 *
 * Kural PanelAccess ile aynı: berber sadece kendi randevularının olayını alır, sahip hepsini.
 * Tek sunucu için bellek içi; birden fazla sunucuda Redis pub/sub gerekir.
 */
@Component
public class LiveHub extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(LiveHub.class);

    private record Client(WebSocketSession session, Long businessId, Long staffId, boolean owner, Instant connectedAt) {}

    private final Map<String, Client> clients = new ConcurrentHashMap<>();
    private final ObjectMapper json;
    private final StaffRepository staffRepository;
    private final AppProperties props;

    public LiveHub(ObjectMapper json, StaffRepository staffRepository, AppProperties props) {
        this.json = json;
        this.staffRepository = staffRepository;
        this.props = props;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        CustomUserDetails user = userOf(session);
        if (user == null || user.getBusinessId() == null || user.getStaffId() == null) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, 5_000, 64 * 1024);
        clients.put(session.getId(), new Client(safe, user.getBusinessId(), user.getStaffId(), user.isOwner(), Instant.now()));
        send(safe, Map.of("type", "HELLO"));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        clients.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        clients.remove(session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // İstemciden mesaj beklenmiyor (uygulamanın "ping"i dahil yok sayılır).
    }

    /** Olayı yetkili açık uygulamalara iletir. Gönderilen bağlantı sayısını döner. */
    public int publish(LiveEvent e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", e.type());
        if (e.title() != null) body.put("title", e.title());
        if (e.body() != null) body.put("body", e.body());
        if (e.appointmentId() != null) body.put("appointmentId", e.appointmentId());
        if (e.date() != null) body.put("date", e.date());
        int sent = 0;
        for (Client c : clients.values()) {
            if (!c.businessId().equals(e.businessId())) continue;
            if (!c.owner() && (e.staffIds() == null || !e.staffIds().contains(c.staffId()))) continue;
            if (send(c.session(), body)) sent++;
        }
        return sent;
    }

    /** Ara sunucular (Caddy, operatör NAT'ı) boştaki bağlantıyı kapatmasın. */
    @Scheduled(fixedDelay = 25_000, initialDelay = 25_000)
    @Transactional(readOnly = true)
    public void keepAlive() {
        Map<Long, Boolean> validityCache = new LinkedHashMap<>();
        for (Client c : clients.values()) {
            boolean valid;
            if (validityCache.containsKey(c.staffId())) {
                valid = validityCache.get(c.staffId());
            } else {
                var staffOpt = staffRepository.findById(c.staffId());
                if (staffOpt.isEmpty()) {
                    valid = false;
                } else {
                    var staff = staffOpt.get();
                    if (!staff.isActive()) {
                        valid = false;
                    } else if (!staff.getBusiness().isActive()) {
                        valid = false;
                    } else if (staff.getCredentialsChangedAt() != null) {
                        Instant credChangedInstant = staff.getCredentialsChangedAt()
                                .atZone(ZoneId.of(props.timezone()))
                                .toInstant();
                        if (credChangedInstant.getEpochSecond() > c.connectedAt().getEpochSecond()) {
                            valid = false;
                        } else {
                            valid = true;
                        }
                    } else {
                        valid = true;
                    }
                }
                validityCache.put(c.staffId(), valid);
            }

            if (!valid) {
                drop(c);
                continue;
            }

            try {
                c.session().sendMessage(new PingMessage(ByteBuffer.allocate(0)));
            } catch (Exception ex) {
                drop(c);
            }
        }
    }

    private boolean send(WebSocketSession s, Map<String, Object> body) {
        try {
            if (!s.isOpen()) {
                clients.remove(s.getId());
                return false;
            }
            s.sendMessage(new TextMessage(json.writeValueAsString(body)));
            return true;
        } catch (Exception ex) {
            log.debug("Anlık olay gönderilemedi: {}", ex.getMessage());
            clients.remove(s.getId());
            return false;
        }
    }

    private void drop(Client c) {
        clients.remove(c.session().getId());
        try {
            c.session().close();
        } catch (Exception ignored) {
            // zaten kapanmış
        }
    }

    private static CustomUserDetails userOf(WebSocketSession session) {
        if (session.getPrincipal() instanceof Authentication a && a.getPrincipal() instanceof CustomUserDetails u) {
            return u;
        }
        return null;
    }
}
