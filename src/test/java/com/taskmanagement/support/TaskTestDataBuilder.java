package com.taskmanagement.support;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.test.util.ReflectionTestUtils;

import com.taskmanagement.task.domain.Task;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

/** Fluent builder for tasks in tests, with sensible defaults (title "Task n", MEDIUM, TODO, fixed time). */
public final class TaskTestDataBuilder {

    public static final Instant DEFAULT_TIME = Instant.parse("2026-12-18T09:00:00.000Z");
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private Long id;
    private Long ownerId = 1L;
    private String title = "Task " + SEQUENCE.incrementAndGet();
    private String description;
    private TaskPriority priority = TaskPriority.MEDIUM;
    private TaskStatus status = TaskStatus.TODO;
    private String idempotencyKey = "key-" + SEQUENCE.incrementAndGet();
    private Instant createdAt = DEFAULT_TIME;
    private Long version;

    private TaskTestDataBuilder() {
    }

    public static TaskTestDataBuilder aTask() {
        return new TaskTestDataBuilder();
    }

    public TaskTestDataBuilder withId(Long id) {
        this.id = id;
        return this;
    }

    public TaskTestDataBuilder withOwnerId(Long ownerId) {
        this.ownerId = ownerId;
        return this;
    }

    public TaskTestDataBuilder withTitle(String title) {
        this.title = title;
        return this;
    }

    public TaskTestDataBuilder withDescription(String description) {
        this.description = description;
        return this;
    }

    public TaskTestDataBuilder withPriority(TaskPriority priority) {
        this.priority = priority;
        return this;
    }

    public TaskTestDataBuilder withStatus(TaskStatus status) {
        this.status = status;
        return this;
    }

    public TaskTestDataBuilder withIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
        return this;
    }

    public TaskTestDataBuilder createdAt(Instant createdAt) {
        this.createdAt = createdAt;
        return this;
    }

    /** Simulates a persisted task (id and version are normally assigned by JPA). */
    public TaskTestDataBuilder persisted(Long id, Long version) {
        this.id = id;
        this.version = version;
        return this;
    }

    public Task build() {
        Task task = Task.create(ownerId, title, description, priority, status, idempotencyKey, createdAt);
        if (id != null) {
            ReflectionTestUtils.setField(task, "id", id);
        }
        if (version != null) {
            ReflectionTestUtils.setField(task, "version", version);
        }
        return task;
    }
}
