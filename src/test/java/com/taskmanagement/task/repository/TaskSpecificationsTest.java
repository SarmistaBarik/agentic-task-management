package com.taskmanagement.task.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TaskSpecificationsTest {

    @ParameterizedTest(name = "[{0}] -> [{1}]")
    @CsvSource(delimiter = '|', value = {
            "100%      | %100\\%%",
            "a_b       | %a\\_b%",
            "c:\\temp  | %c:\\\\temp%",
            "*star*    | %*star*%",
            "\"quoted\" | %\"quoted\"%",
            "R&D       | %r&d%"
    })
    @DisplayName("AC-07.6 / EC-21 LIKE metacharacters escaped; *, \" and & unchanged")
    void escaping(String input, String expected) {
        assertThat(TaskSpecifications.toLikePattern(input)).isEqualTo(expected);
    }

    @Test
    @DisplayName("Lower-cases with Locale.ROOT and keeps inner spaces (phrase match)")
    void lowerCasesWithRootLocale() {
        assertThat(TaskSpecifications.toLikePattern("QUARTERLY Report")).isEqualTo("%quarterly report%");
        assertThat(TaskSpecifications.toLikePattern("TITLE")).isEqualTo("%title%");
    }
}
