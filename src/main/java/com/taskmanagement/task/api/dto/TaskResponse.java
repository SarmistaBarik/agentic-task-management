package com.taskmanagement.task.api.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

/** Task resource. Timestamps are ISO-8601 UTC with milliseconds, e.g. {@code 2026-12-18T10:15:30.123Z}. */
public record TaskResponse(
        Long id,
        String title,
        String description,
        TaskPriority priority,
        TaskStatus status,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TaskResponse.TIMESTAMP_PATTERN, timezone = "UTC")
        Instant createdAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TaskResponse.TIMESTAMP_PATTERN, timezone = "UTC")
        Instant updatedAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = TaskResponse.TIMESTAMP_PATTERN, timezone = "UTC")
        Instant completedAt,
        Long version) {

    static final String TIMESTAMP_PATTERN = "yyyy-MM-dd'T'HH:mm:ss.SSSX";
}
