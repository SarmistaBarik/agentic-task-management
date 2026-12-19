package com.taskmanagement.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class NotBlankTextValidatorTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    record Text(@NotBlankText String value) {
    }

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    @DisplayName("null is invalid (title is required)")
    void nullIsInvalid() {
        assertThat(validator.validate(new Text(null))).hasSize(1);
    }

    @ParameterizedTest(name = "[{index}] blank value {0} is invalid")
    @ValueSource(strings = {"", "   ", "\t\n", "\u2003", "\u3000", " \u2003\u3000 \u2028"})
    @DisplayName("BR-03 empty, ASCII-whitespace and Unicode-whitespace-only values are invalid (M-1)")
    void blankIsInvalid(String value) {
        assertThat(validator.validate(new Text(value))).hasSize(1);
    }

    @ParameterizedTest(name = "[{index}] {0} is valid")
    @ValueSource(strings = {"a", "  a  ", "\u2003a\u3000", "\uD83D\uDE00", "Prepare quarterly report"})
    @DisplayName("values with at least one non-whitespace character are valid")
    void textIsValid(String value) {
        assertThat(validator.validate(new Text(value))).isEmpty();
    }
}
