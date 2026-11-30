package com.bunyaminbanazili.berberrandevusistemi.account;

import com.bunyaminbanazili.berberrandevusistemi.entity.AccountCode;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.CodePurpose;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AccountCodeRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CodeHasher;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 6 haneli tek kullanımlık kodlar: üretir, e-postayla gönderir, doğrular.
 * Kurallar: yeni kod eskisini geçersiz kılar; 5 yanlış denemede kod yanar; aynı amaçla en fazla dakikada bir kod.
 * Çağıran metodun işlemi (transaction) içinde çalışır.
 */
@Service
public class AccountCodeService {

    public static final int MAX_ATTEMPTS = 5;
    public static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccountCodeRepository codes;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final CodeHasher hasher;

    public AccountCodeService(AccountCodeRepository codes, ApplicationEventPublisher events, Clock clock,
                              CodeHasher hasher) {
        this.codes = codes;
        this.events = events;
        this.clock = clock;
        this.hasher = hasher;
    }

    /** Son koddan bu yana bekleme süresi doldu mu (aynı adrese art arda e-posta yağmasın). */
    public boolean canIssue(Staff staff, CodePurpose purpose) {
        return codes.findFirstByStaffIdAndPurposeOrderByCreatedAtDesc(staff.getId(), purpose)
                .map(c -> !c.getCreatedAt().plus(RESEND_COOLDOWN).isAfter(now()))
                .orElse(true);
    }

    /** Yeni kod üretir, eskileri geçersiz kılar ve e-postayı (işlem bitince) gönderir. */
    public void issueAndSend(Staff staff, CodePurpose purpose) {
        LocalDateTime now = now();
        codes.invalidateAll(staff.getId(), purpose, now);
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        AccountCode c = new AccountCode();
        c.setStaff(staff);
        c.setPurpose(purpose);
        c.setCodeHash(hasher.hash(code));
        c.setCreatedAt(now);
        c.setExpiresAt(now.plus(validity(purpose)));
        codes.save(c);
        events.publishEvent(message(staff, purpose, code));
    }

    /**
     * Kodu doğrular ve kullanıldı olarak işaretler. Yanlışsa deneme sayısını artırır ve BadRequestException fırlatır;
     * çağıran metot deneme sayısının kaydedilmesi için noRollbackFor = BadRequestException kullanmalıdır.
     */
    public void consume(Staff staff, CodePurpose purpose, String code) {
        check(staff, purpose, code).setUsedAt(now());
    }

    /**
     * Kodu doğrular ama kullanılmış saymaz (ekranda "kod doğru, yeni şifreye geç" adımı için).
     * Yanlış deneme {@link #consume} ile aynı sayaca yazılır; 5 yanlışta kod yanar.
     */
    public AccountCode check(Staff staff, CodePurpose purpose, String code) {
        String invalid = "Kod hatalı veya süresi dolmuş. Yeni kod isteyebilirsiniz.";
        AccountCode c = codes.findFirstByStaffIdAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(staff.getId(), purpose)
                .orElseThrow(() -> new BadRequestException(invalid));
        LocalDateTime now = now();
        if (c.getExpiresAt().isBefore(now) || c.getAttempts() >= MAX_ATTEMPTS) {
            c.setUsedAt(now);
            throw new BadRequestException(invalid);
        }
        String given = code == null ? "" : code.replaceAll("\\s", "");
        if (!hasher.matches(given, c.getCodeHash())) {
            c.setAttempts(c.getAttempts() + 1);
            if (c.getAttempts() >= MAX_ATTEMPTS) c.setUsedAt(now);
            throw new BadRequestException(invalid);
        }
        return c;
    }

    private static Duration validity(CodePurpose purpose) {
        return purpose == CodePurpose.PASSWORD_RESET ? Duration.ofMinutes(15) : Duration.ofHours(24);
    }

    private static MailMessage message(Staff staff, CodePurpose purpose, String code) {
        String hello = "Merhaba " + staff.getFullName() + ",\n\n";
        String footer = "\n\nBu isteği siz yapmadıysanız bu e-postayı yok sayabilirsiniz.\n\nHadiBakıma";
        return switch (purpose) {
            case EMAIL_VERIFY -> new MailMessage(staff.getEmail(), "HadiBakıma doğrulama kodunuz: " + code,
                    hello + "E-posta adresinizi doğrulamak için uygulamaya şu kodu girin:\n\n    " + code
                            + "\n\nKod 24 saat geçerlidir. Doğrulamadan sonra işletme sayfanız müşterilere açılır." + footer);
            case PASSWORD_RESET -> new MailMessage(staff.getEmail(), "HadiBakıma şifre sıfırlama kodunuz: " + code,
                    hello + "Şifrenizi sıfırlamak için uygulamaya şu kodu girin:\n\n    " + code
                            + "\n\nKod 15 dakika geçerlidir. Şifre değişince diğer cihazlardaki oturumlar kapanır." + footer);
        };
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
