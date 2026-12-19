package com.taskmanagement.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class MaxCodePointsValidator implements ConstraintValidator<MaxCodePoints, CharSequence> {

    private int max;
    private boolean trimmed;

    @Override
    public void initialize(MaxCodePoints annotation) {
        this.max = annotation.value();
        this.trimmed = annotation.trimmed();
    }

    @Override
    public boolean isValid(CharSequence value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        String text = trimmed ? value.toString().strip() : value.toString();
        return text.codePointCount(0, text.length()) <= max;
    }
}
