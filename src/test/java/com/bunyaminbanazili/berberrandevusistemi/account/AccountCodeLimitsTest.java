package com.bunyaminbanazili.berberrandevusistemi.account;

import com.bunyaminbanazili.berberrandevusistemi.entity.AccountCode;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.CodePurpose;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AccountCodeRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CodeHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AccountCodeLimitsTest {

    @Mock
    private AccountCodeRepository codes;

    @Mock
    private ApplicationEventPublisher events;

    @Mock
    private CodeHasher hasher;

    private Clock fixedClock;
    private AccountCodeService service;
    private Staff staff;
    private LocalDateTime baseTime;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        baseTime = LocalDateTime.of(2025, 1, 15, 12, 0, 0);
        fixedClock = Clock.fixed(baseTime.atOffset(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
        service = new AccountCodeService(codes, events, fixedClock, hasher);

        staff = new Staff();
        staff.setId(1L);
        staff.setFullName("Test Kullanıcı");
        staff.setEmail("test@example.com");
    }

    @Test
    void canIssue_false_when_daily_code_limit_reached() {
        // countByStaffIdAndPurposeAndCreatedAtAfter returns 5 (limit reached)
        when(codes.countByStaffIdAndPurposeAndCreatedAtAfter(eq(1L), eq(CodePurpose.PASSWORD_RESET), any(LocalDateTime.class)))
                .thenReturn(5L);

        boolean result = service.canIssue(staff, CodePurpose.PASSWORD_RESET);

        assertThat(result).isFalse();
        verify(codes).countByStaffIdAndPurposeAndCreatedAtAfter(eq(1L), eq(CodePurpose.PASSWORD_RESET), any(LocalDateTime.class));
        // Should not check cooldown when daily limit reached
        verify(codes, never()).findFirstByStaffIdAndPurposeOrderByCreatedAtDesc(anyLong(), any());
    }

    @Test
    void canIssue_true_when_under_daily_limit_and_cooldown_passed() {
        // countByStaffIdAndPurposeAndCreatedAtAfter returns 4 (under limit)
        when(codes.countByStaffIdAndPurposeAndCreatedAtAfter(eq(1L), eq(CodePurpose.PASSWORD_RESET), any(LocalDateTime.class)))
                .thenReturn(4L);

        // Last code was 2 minutes ago (cooldown is 60 seconds, so it's passed)
        LocalDateTime twoMinutesAgo = baseTime.minusMinutes(2);
        AccountCode lastCode = new AccountCode();
        lastCode.setCreatedAt(twoMinutesAgo);
        when(codes.findFirstByStaffIdAndPurposeOrderByCreatedAtDesc(eq(1L), eq(CodePurpose.PASSWORD_RESET)))
                .thenReturn(Optional.of(lastCode));

        boolean result = service.canIssue(staff, CodePurpose.PASSWORD_RESET);

        assertThat(result).isTrue();
        verify(codes).countByStaffIdAndPurposeAndCreatedAtAfter(eq(1L), eq(CodePurpose.PASSWORD_RESET), any(LocalDateTime.class));
        verify(codes).findFirstByStaffIdAndPurposeOrderByCreatedAtDesc(eq(1L), eq(CodePurpose.PASSWORD_RESET));
    }

    @Test
    void check_throws_when_daily_wrong_attempts_limit_reached() {
        // sumAttemptsSince returns 10 (limit reached)
        when(codes.sumAttemptsSince(eq(1L), eq(CodePurpose.PASSWORD_RESET), any(LocalDateTime.class)))
                .thenReturn(10L);

        assertThatThrownBy(() -> service.check(staff, CodePurpose.PASSWORD_RESET, "123456"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("24 saat");

        // Sıra önemli: önce kilitli kod okuması, sonra günlük sayaç (yoksa eşzamanlı istekler sınırı aşar)
        var order = org.mockito.Mockito.inOrder(codes);
        order.verify(codes).findFirstByStaffIdAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(eq(1L), eq(CodePurpose.PASSWORD_RESET));
        order.verify(codes).sumAttemptsSince(eq(1L), eq(CodePurpose.PASSWORD_RESET), any(LocalDateTime.class));
    }

    @Test
    void check_returns_code_when_under_daily_wrong_limit_and_code_valid() {
        // sumAttemptsSince returns 9 (under limit)
        when(codes.sumAttemptsSince(eq(1L), eq(CodePurpose.PASSWORD_RESET), any(LocalDateTime.class)))
                .thenReturn(9L);

        // Valid code exists
        AccountCode validCode = new AccountCode();
        validCode.setStaff(staff);
        validCode.setPurpose(CodePurpose.PASSWORD_RESET);
        validCode.setCodeHash("hashed-code");
        validCode.setCreatedAt(baseTime.minusMinutes(5));
        validCode.setExpiresAt(baseTime.plusMinutes(10)); // future
        validCode.setAttempts(0);
        validCode.setUsedAt(null);

        when(codes.findFirstByStaffIdAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(eq(1L), eq(CodePurpose.PASSWORD_RESET)))
                .thenReturn(Optional.of(validCode));

        when(hasher.matches(eq("123456"), eq("hashed-code"))).thenReturn(true);

        AccountCode result = service.check(staff, CodePurpose.PASSWORD_RESET, "123456");

        assertThat(result).isSameAs(validCode);
        verify(codes).sumAttemptsSince(eq(1L), eq(CodePurpose.PASSWORD_RESET), any(LocalDateTime.class));
        verify(codes).findFirstByStaffIdAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(eq(1L), eq(CodePurpose.PASSWORD_RESET));
        verify(hasher).matches(eq("123456"), eq("hashed-code"));
    }
}
