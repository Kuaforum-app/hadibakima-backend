package com.bunyaminbanazili.berberrandevusistemi.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private ResponseEntity<ApiErrorResponse> build(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiErrorResponse(status.value(), message));
    }

    @ExceptionHandler({ResourceNotFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<ApiErrorResponse> notFound(Exception ex) {
        String msg = ex instanceof ResourceNotFoundException ? ex.getMessage() : "Bulunamadı";
        return build(HttpStatus.NOT_FOUND, msg);
    }

    @ExceptionHandler({ResourceAlreadyExistsException.class, ConflictException.class})
    public ResponseEntity<ApiErrorResponse> conflict(RuntimeException ex) {
        String errorCode = ex instanceof ConflictException c ? c.getErrorCode() : null;
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiErrorResponse(HttpStatus.CONFLICT.value(), ex.getMessage(), errorCode));
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ApiErrorResponse> badRequest(BadRequestException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> illegalArgument(IllegalArgumentException ex) {
        log.warn("Geçersiz istek: {}", ex.getMessage());
        return build(HttpStatus.BAD_REQUEST, "Geçersiz istek");
    }

    @ExceptionHandler({ForbiddenException.class, AccessDeniedException.class})
    public ResponseEntity<ApiErrorResponse> forbidden(RuntimeException ex) {
        String msg = ex instanceof ForbiddenException ? ex.getMessage() : "Bu işlem için yetkiniz yok";
        return build(HttpStatus.FORBIDDEN, msg);
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ApiErrorResponse> tooMany(TooManyRequestsException ex) {
        Long retryAfter = ex.getRetryAfterSeconds();
        if (retryAfter != null) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter))
                    .body(new ApiErrorResponse(HttpStatus.TOO_MANY_REQUESTS.value(), ex.getMessage()));
        }
        return build(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiErrorResponse> badCredentials(BadCredentialsException ex) {
        return build(HttpStatus.UNAUTHORIZED, "E-posta veya şifre hatalı");
    }

    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ApiErrorResponse> disabled(DisabledException ex) {
        return build(HttpStatus.UNAUTHORIZED, "Hesabınız pasif durumda");
    }

    @ExceptionHandler(TotpRequiredException.class)
    public ResponseEntity<ApiErrorResponse> totpRequired(TotpRequiredException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ApiErrorResponse(HttpStatus.UNAUTHORIZED.value(), ex.getMessage(), "TOTP_REQUIRED"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> validation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fe -> errors.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
        String first = errors.values().stream().findFirst().orElse("Geçersiz istek");
        return ResponseEntity.badRequest()
                .body(new ApiErrorResponse(HttpStatus.BAD_REQUEST.value(), first, null, errors));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<ApiErrorResponse> unreadable(Exception ex, jakarta.servlet.http.HttpServletRequest req) {
        // Hangi alanın okunamadığı hem loga hem yanıta yazılır (yalnız alan adı; değer/kişisel veri yazılmaz)
        String field = unreadableField(ex);
        log.warn("Okunamayan istek {} {}: {} ({})", req.getMethod(), req.getRequestURI(),
                field == null ? "-" : field, ex.getClass().getSimpleName());
        return build(HttpStatus.BAD_REQUEST, field == null ? "İstek biçimi hatalı" : "İstek biçimi hatalı: " + field);
    }

    private static String unreadableField(Exception ex) {
        if (ex instanceof MethodArgumentTypeMismatchException m) return m.getName();
        if (ex instanceof MissingServletRequestParameterException m) return m.getParameterName() + " (eksik)";
        Throwable c = ex.getCause();
        if (c instanceof com.fasterxml.jackson.databind.JsonMappingException j && !j.getPath().isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (var ref : j.getPath()) {
                if (ref.getFieldName() != null) sb.append(sb.length() == 0 ? "" : ".").append(ref.getFieldName());
                else if (ref.getIndex() >= 0) sb.append('[').append(ref.getIndex()).append(']');
            }
            return sb.length() == 0 ? null : sb.toString();
        }
        return null;
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> tooLarge(MaxUploadSizeExceededException ex) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, "Dosya çok büyük");
    }

    /** İstemci bağlantıyı kesti (ör. video izlenirken ileri sarma, sayfadan çıkma): hata değil, yanıt yazılamaz. */
    @ExceptionHandler({org.apache.catalina.connector.ClientAbortException.class,
            org.springframework.web.context.request.async.AsyncRequestNotUsableException.class})
    public void clientAborted(Exception ex) {
        log.debug("İstemci bağlantıyı kesti: {}", ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> unexpected(Exception ex) {
        log.error("Beklenmeyen hata", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir hata oluştu");
    }
}
