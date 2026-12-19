package com.taskmanagement.common.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Maximum length counted in Unicode code points (user-perceived characters; an emoji counts as one), optionally
 * after trimming leading/trailing whitespace (A-06). {@code null} is valid.
 */
@Documented
@Constraint(validatedBy = MaxCodePointsValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxCodePoints {

    int value();

    boolean trimmed() default false;

    String message() default "{validation.maxCodePoints}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
