package com.bunyaminbanazili.berberrandevusistemi.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Güvenli şifre (bkz. PasswordPolicy). Boş/null geçerli sayılır; zorunluluk için @NotBlank ile birlikte kullanın. */
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = StrongPasswordValidator.class)
public @interface StrongPassword {
    String message() default "Şifre yeterince güvenli değil";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
