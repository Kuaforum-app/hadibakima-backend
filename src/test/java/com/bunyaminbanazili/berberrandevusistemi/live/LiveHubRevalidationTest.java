package com.bunyaminbanazili.berberrandevusistemi.live;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class LiveHubRevalidationTest {

    @Mock
    StaffRepository staffRepository;

    @Mock
    AppProperties props;

    @Mock
    WebSocketSession session;

    @Mock
    ObjectMapper objectMapper;

    LiveHub liveHub;

    @BeforeEach
    void setUp() {
        liveHub = new LiveHub(new ObjectMapper(), staffRepository, props);
        when(props.timezone()).thenReturn("Europe/Istanbul");
        when(session.getId()).thenReturn("s1");
        when(session.isOpen()).thenReturn(true);
    }

    @Test
    void keepAlive_staffActiveBusinessActiveCredentialsNull_doesNotClose() throws Exception {
        // given
        Staff staff = new Staff();
        staff.setId(7L);
        staff.setActive(true);
        Business business = new Business();
        business.setActive(true);
        staff.setBusiness(business);
        staff.setCredentialsChangedAt(null);

        CustomUserDetails user = new CustomUserDetails(7L, 3L, "a@b.com", "x", "OWNER", true);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(user, null, List.of());
        when(session.getPrincipal()).thenReturn(auth);

        when(staffRepository.findById(7L)).thenReturn(Optional.of(staff));

        // when - afterConnectionEstablished
        liveHub.afterConnectionEstablished(session);

        // then - keepAlive should not close session
        liveHub.keepAlive();

        verify(session, never()).close();
        verify(session, never()).close(any(CloseStatus.class));
    }

    @Test
    void keepAlive_staffInactive_closesSession() throws Exception {
        // given
        Staff staff = new Staff();
        staff.setId(7L);
        staff.setActive(false);
        Business business = new Business();
        business.setActive(true);
        staff.setBusiness(business);
        staff.setCredentialsChangedAt(null);

        CustomUserDetails user = new CustomUserDetails(7L, 3L, "a@b.com", "x", "OWNER", true);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(user, null, List.of());
        when(session.getPrincipal()).thenReturn(auth);

        when(staffRepository.findById(7L)).thenReturn(Optional.of(staff));

        // when - afterConnectionEstablished
        liveHub.afterConnectionEstablished(session);

        // then - keepAlive should close session
        liveHub.keepAlive();

        verify(session).close();
    }

    @Test
    void keepAlive_credentialsChangedAfterConnect_closesSession() throws Exception {
        // given
        Staff staff = new Staff();
        staff.setId(7L);
        staff.setActive(true);
        Business business = new Business();
        business.setActive(true);
        staff.setBusiness(business);
        // credentialsChangedAt = now + 1 hour (after connection)
        LocalDateTime future = LocalDateTime.now().plusHours(1);
        staff.setCredentialsChangedAt(future);

        CustomUserDetails user = new CustomUserDetails(7L, 3L, "a@b.com", "x", "OWNER", true);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(user, null, List.of());
        when(session.getPrincipal()).thenReturn(auth);

        when(staffRepository.findById(7L)).thenReturn(Optional.of(staff));

        // when - afterConnectionEstablished
        liveHub.afterConnectionEstablished(session);

        // then - keepAlive should close session because credentials changed after connection
        liveHub.keepAlive();

        verify(session).close();
    }
}
