package com.taskmanagement.task.api.dto;

import java.util.List;

import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

/** One page of tasks, page metadata and an echo of the normalised criteria actually applied (AC-09.3). */
public record TaskPageResponse(List<TaskResponse> content, PageMetadata page, AppliedCriteria criteria) {

    public record PageMetadata(int number, int size, long totalElements, int totalPages) {
    }

    public record AppliedCriteria(String q, List<TaskStatus> status, List<TaskPriority> priority) {
    }
}
