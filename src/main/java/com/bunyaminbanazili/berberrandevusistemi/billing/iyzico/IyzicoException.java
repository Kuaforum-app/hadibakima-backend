package com.bunyaminbanazili.berberrandevusistemi.billing.iyzico;

/** iyzico istemci hataları. Mesajda anahtar veya istek gövdesi bulunmaz. */
public class IyzicoException extends RuntimeException {

    private final String errorCode;
    private final int httpStatus;
    private final boolean uncertain;

    public IyzicoException(String message, String errorCode, int httpStatus, boolean uncertain) {
        super(message);
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
        this.uncertain = uncertain;
    }

    public IyzicoException(String message, String errorCode, int httpStatus, boolean uncertain, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
        this.uncertain = uncertain;
    }

    public String errorCode() {
        return errorCode;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public boolean uncertain() {
        return uncertain;
    }
}
