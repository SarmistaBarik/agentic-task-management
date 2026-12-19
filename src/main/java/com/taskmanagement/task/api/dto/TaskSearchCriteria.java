package com.taskmanagement.task.api.dto;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import com.taskmanagement.common.validation.MaxCodePoints;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Query parameters of {@code GET /api/v1/tasks}. {@code status} and {@code priority} accept repeated and
 * comma-separated values. Missing values get their defaults; there is deliberately no sort parameter (BR-19).
 */
public record TaskSearchCriteria(
        @MaxCodePoints(value = 200, trimmed = true, message = "{task.search.size}")
        String q,

        Set<TaskStatus> status,

        Set<TaskPriority> priority,

        @Min(value = 0, message = "{task.page.min}")
        Integer page,

        @Min(value = 1, message = "{task.size.range}")
        @Max(value = 100, message = "{task.size.range}")
        Integer size) {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;

    public TaskSearchCriteria {
        status = status == null || status.isEmpty()
                ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(status));
        priority = priority == null || priority.isEmpty()
                ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(priority));
        page = page == null ? DEFAULT_PAGE : page;
        size = size == null ? DEFAULT_SIZE : size;
    }

    /** Search text actually applied: trimmed, or {@code null} when blank (BR-17). */
    public String normalizedQuery() {
        if (q == null || q.isBlank()) {
            return null;
        }
        return q.strip();
    }
}
