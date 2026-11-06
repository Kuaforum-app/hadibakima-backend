package com.bunyaminbanazili.berberrandevusistemi.exception;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Tüm hatalar bu biçimde döner:
 * {"code":409,"errorCode":"SLOT_TAKEN","message":"Seçilen saat artık müsait değil","fieldErrors":null}
 * errorCode makine okunur ve kararlıdır; message yalnız insan içindir (değişebilir).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(int code, String message, String errorCode, Map<String, String> fieldErrors) {

    public ApiErrorResponse(int code, String message) {
        this(code, message, null, null);
    }

    public ApiErrorResponse(int code, String message, String errorCode) {
        this(code, message, errorCode, null);
    }
}
