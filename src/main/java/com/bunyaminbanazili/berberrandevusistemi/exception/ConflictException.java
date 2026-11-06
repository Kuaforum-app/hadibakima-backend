package com.bunyaminbanazili.berberrandevusistemi.exception;

/** Çakışma, örn. saat dolu (409) */
public class ConflictException extends RuntimeException {

    /**
     * İstemcinin tanıdığı kararlı kod. Arayüz artık Türkçe mesaj metnine bağlı değil:
     * mesaj değişse de istemci doğru akışı izler.
     */
    public static final String SLOT_TAKEN = "SLOT_TAKEN";

    private final String errorCode;

    public ConflictException(String message) {
        this(message, null);
    }

    public ConflictException(String message, String errorCode) {
        super(message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }

    /** Saat/süre çakışması: seçilen aralık artık müsait değil. */
    public static ConflictException slotTaken(String message) {
        return new ConflictException(message, SLOT_TAKEN);
    }
}
