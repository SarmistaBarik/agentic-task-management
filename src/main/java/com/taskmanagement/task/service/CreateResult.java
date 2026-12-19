package com.taskmanagement.task.service;

import java.util.Objects;

import com.taskmanagement.task.domain.Task;

/** Outcome of an idempotent create: the task and whether it is a replay of an earlier request (BR-21). */
public record CreateResult(Task task, boolean replayed) {

    public CreateResult {
        Objects.requireNonNull(task, "task");
    }

    public static CreateResult created(Task task) {
        return new CreateResult(task, false);
    }

    public static CreateResult replayed(Task task) {
        return new CreateResult(task, true);
    }
}
