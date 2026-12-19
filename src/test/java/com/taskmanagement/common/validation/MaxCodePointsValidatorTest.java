package com.taskmanagement.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class MaxCodePointsValidatorTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    record Trimmed(@MaxCodePoints(value = 200, trimmed = true) String text) {
    }

    record Untrimmed(@MaxCodePoints(value = 5) String text) {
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
    @DisplayName("null is valid (presence is checked by @NotBlank)")
    void nullIsValid() {
        assertThat(validator.validate(new Trimmed(null))).isEmpty();
    }

    @ParameterizedTest(name = "{0} characters -> valid={1}")
    @CsvSource({"0, true", "1, true", "199, true", "200, true", "201, false"})
    @DisplayName("BR-04 / EC-02 title boundary at 200 code points")
    void boundaries(int length, boolean valid) {
        assertThat(validator.validate(new Trimmed("a".repeat(length))).isEmpty()).isEqualTo(valid);
    }

    @Test
    @DisplayName("EC-03 200 emoji (400 UTF-16 units) count as 200 characters")
    void emojiCountAsOne() {
        String emoji = "\uD83D\uDE00".repeat(200);
        assertThat(emoji.length()).isEqualTo(400);
        assertThat(validator.validate(new Trimmed(emoji))).isEmpty();
        assertThat(validator.validate(new Trimmed(emoji + "\uD83D\uDE00"))).hasSize(1);
    }

    @Test
    @DisplayName("BR-05 trimmed option ignores leading and trailing whitespace")
    void trimmedIgnoresOuterSpaces() {
        assertThat(validator.validate(new Trimmed("   " + "a".repeat(200) + "   "))).isEmpty();
    }

    @Test
    @DisplayName("Without trimming, outer spaces count")
    void untrimmedCountsSpaces() {
        Set<ConstraintViolation<Untrimmed>> violations = validator.validate(new Untrimmed(" abcde"));
        assertThat(violations).hasSize(1);
        assertThat(violations.iterator().next().getMessage()).isEqualTo("Must be 5 characters or fewer.");
    }
}
