package com.bunyaminbanazili.berberrandevusistemi.validation;

import com.bunyaminbanazili.berberrandevusistemi.util.PasswordPolicy;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class StrongPasswordValidator implements ConstraintValidator<StrongPassword, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext ctx) {
        if (value == null || value.isEmpty()) return true;
        String problem = PasswordPolicy.problem(value);
        if (problem == null) return true;
        // Kullanıcıya genel mesaj yerine neyin eksik olduğunu söyle
        ctx.disableDefaultConstraintViolation();
        ctx.buildConstraintViolationWithTemplate(problem.replace("{", "").replace("}", "")).addConstraintViolation();
        return false;
    }
}
