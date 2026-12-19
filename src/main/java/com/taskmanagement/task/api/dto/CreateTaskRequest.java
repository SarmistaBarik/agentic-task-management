package com.taskmanagement.task.api.dto;

import com.taskmanagement.common.validation.MaxCodePoints;
import com.taskmanagement.common.validation.NotBlankText;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

/** Body of {@code POST /api/v1/tasks}. Priority and status are optional (defaults MEDIUM / TODO). */
public record CreateTaskRequest(
        @NotBlankText(message = "{task.title.required}")
        @MaxCodePoints(value = 200, trimmed = true, message = "{task.title.size}")
        String title,

        @MaxCodePoints(value = 5000, message = "{task.description.size}")
        String description,

        TaskPriority priority,

        TaskStatus status) {
}
