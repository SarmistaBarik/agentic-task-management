package com.taskmanagement.task.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Arrays;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.taskmanagement.support.TaskTestDataBuilder;

class TaskTest {

    private static final Instant T0 = Instant.parse("2026-12-18T09:00:00.000Z");
    private static final Instant T1 = Instant.parse("2026-12-18T10:00:00.000Z");

    @Test
    @DisplayName("BR-12 create sets createdAt = updatedAt = now and leaves completedAt empty for TODO")
    void createSetsTimestamps() {
        Task task = Task.create(1L, "Title", null, TaskPriority.HIGH, TaskStatus.TODO, "k1", T0);

        assertThat(task.getCreatedAt()).isEqualTo(T0);
        assertThat(task.getUpdatedAt()).isEqualTo(T0);
        assertThat(task.getCompletedAt()).isNull();
        assertThat(task.getOwnerId()).isEqualTo(1L);
        assertThat(task.getIdempotencyKey()).isEqualTo("k1");
    }

    @Test
    @DisplayName("BR-03 / M-1 the entity refuses a blank title on create and on edit, including Unicode spaces")
    void blankTitleRejected() {
        assertThatThrownBy(() -> Task.create(1L, "", null, TaskPriority.LOW, TaskStatus.TODO, "k1", T0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Task.create(1L, "\u2003\u3000", null, TaskPriority.LOW, TaskStatus.TODO, "k1", T0))
                .isInstanceOf(IllegalArgumentException.class);

        Task task = TaskTestDataBuilder.aTask().withTitle("Original").createdAt(T0).build();
        assertThatThrownBy(() -> task.applyEdit("\u2003", null, TaskPriority.MEDIUM, TaskStatus.TODO, T1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(task.getTitle()).isEqualTo("Original");
        assertThat(task.getUpdatedAt()).isEqualTo(T0);
    }

    @Test
    @DisplayName("AC-01.8 / BR-13 creating a COMPLETED task records the completion time")
    void createCompletedSetsCompletedAt() {
        Task task = Task.create(1L, "Title", null, TaskPriority.LOW, TaskStatus.COMPLETED, "k1", T0);

        assertThat(task.getCompletedAt()).isEqualTo(T0);
    }

    @Test
    @DisplayName("BR-12 / EC-08 applying identical values reports no change and touches nothing")
    void noChangeEdit() {
        Task task = TaskTestDataBuilder.aTask().withTitle("Same").withDescription("Desc")
                .withStatus(TaskStatus.COMPLETED).createdAt(T0).build();

        boolean changed = task.applyEdit("Same", "Desc", TaskPriority.MEDIUM, TaskStatus.COMPLETED, T1);

        assertThat(changed).isFalse();
        assertThat(task.getUpdatedAt()).isEqualTo(T0);
        assertThat(task.getCompletedAt()).isEqualTo(T0);
    }

    @Test
    @DisplayName("AC-02.1 changing the title refreshes updatedAt")
    void titleChangeRefreshesUpdatedAt() {
        Task task = TaskTestDataBuilder.aTask().createdAt(T0).build();

        boolean changed = task.applyEdit("New title", null, TaskPriority.MEDIUM, TaskStatus.TODO, T1);

        assertThat(changed).isTrue();
        assertThat(task.getTitle()).isEqualTo("New title");
        assertThat(task.getUpdatedAt()).isEqualTo(T1);
        assertThat(task.getCreatedAt()).isEqualTo(T0);
    }

    @Test
    @DisplayName("AC-04.1 changing priority LOW to HIGH")
    void priorityChange() {
        Task task = TaskTestDataBuilder.aTask().withPriority(TaskPriority.LOW).createdAt(T0).build();

        assertThat(task.applyEdit(task.getTitle(), null, TaskPriority.HIGH, TaskStatus.TODO, T1)).isTrue();
        assertThat(task.getPriority()).isEqualTo(TaskPriority.HIGH);
    }

    @Test
    @DisplayName("AC-02.6 / A-08 editing the title of a COMPLETED task keeps completedAt")
    void editingCompletedTaskKeepsCompletedAt() {
        Task task = TaskTestDataBuilder.aTask().withStatus(TaskStatus.COMPLETED).createdAt(T0).build();

        assertThat(task.applyEdit("Edited", null, TaskPriority.MEDIUM, TaskStatus.COMPLETED, T1)).isTrue();
        assertThat(task.getCompletedAt()).isEqualTo(T0);
        assertThat(task.getUpdatedAt()).isEqualTo(T1);
    }

    @Test
    @DisplayName("Description change from text to null counts as a change")
    void clearingDescriptionIsAChange() {
        Task task = TaskTestDataBuilder.aTask().withDescription("text").createdAt(T0).build();

        assertThat(task.applyEdit(task.getTitle(), null, TaskPriority.MEDIUM, TaskStatus.TODO, T1)).isTrue();
        assertThat(task.getDescription()).isNull();
    }

    static Stream<Arguments> allStatusPairs() {
        return Arrays.stream(TaskStatus.values())
                .flatMap(from -> Arrays.stream(TaskStatus.values()).map(to -> Arguments.of(from, to)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("allStatusPairs")
    @DisplayName("BR-10 / BR-13 every status transition is allowed and completedAt follows the status")
    void everyTransitionAllowed(TaskStatus from, TaskStatus to) {
        Task task = TaskTestDataBuilder.aTask().withStatus(from).createdAt(T0).build();

        boolean changed = task.applyEdit(task.getTitle(), null, TaskPriority.MEDIUM, to, T1);

        assertThat(task.getStatus()).isEqualTo(to);
        assertThat(changed).isEqualTo(from != to);
        if (to != TaskStatus.COMPLETED) {
            assertThat(task.getCompletedAt()).isNull();
        } else if (from == TaskStatus.COMPLETED) {
            assertThat(task.getCompletedAt()).isEqualTo(T0);
        } else {
            assertThat(task.getCompletedAt()).isEqualTo(T1);
        }
        assertThat(task.getUpdatedAt()).isEqualTo(from != to ? T1 : T0);
    }

    @Test
    @DisplayName("AC-04.2 / AC-05.5 exactly three priorities and three statuses exist")
    void enumValues() {
        assertThat(TaskPriority.values()).containsExactly(TaskPriority.LOW, TaskPriority.MEDIUM, TaskPriority.HIGH);
        assertThat(TaskStatus.values()).containsExactly(TaskStatus.TODO, TaskStatus.IN_PROGRESS, TaskStatus.COMPLETED);
    }
}
