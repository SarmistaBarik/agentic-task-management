package com.taskmanagement.common.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * The value must be present and contain at least one non-whitespace character (BR-03).
 *
 * <p>Unlike {@code @NotBlank}, whose check uses {@link String#trim()} (only characters up to U+0020), this uses
 * {@link String#isBlank()}, the same whitespace definition as the {@link String#strip()} applied before saving. A value
 * made only of Unicode spaces such as U+2003 or U+3000 is therefore rejected instead of being saved as empty.
 */
@Documented
@Constraint(validatedBy = NotBlankTextValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface NotBlankText {

    String message() default "{validation.notBlankText}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
