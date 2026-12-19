package com.taskmanagement.task.api.dto;

import com.taskmanagement.common.validation.MaxCodePoints;
import com.taskmanagement.common.validation.NotBlankText;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

import jakarta.validation.constraints.NotNull;

/** Body of {@code PUT /api/v1/tasks/{id}}: full replacement of the editable fields plus the concurrency token. */
public record UpdateTaskRequest(
        @NotBlankText(message = "{task.title.required}")
        @MaxCodePoints(value = 200, trimmed = true, message = "{task.title.size}")
        String title,

        @MaxCodePoints(value = 5000, message = "{task.description.size}")
        String description,

        @NotNull(message = "{task.priority.required}")
        TaskPriority priority,

        @NotNull(message = "{task.status.required}")
        TaskStatus status,

        @NotNull(message = "{task.version.required}")
        Long version) {
}
