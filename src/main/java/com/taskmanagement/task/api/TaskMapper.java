package com.taskmanagement.task.api;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import com.taskmanagement.task.api.dto.TaskPageResponse;
import com.taskmanagement.task.api.dto.TaskResponse;
import com.taskmanagement.task.api.dto.TaskSearchCriteria;
import com.taskmanagement.task.domain.Task;

/** Converts entities to API representations. Applies no business rules. */
@Component
public class TaskMapper {

    public TaskResponse toResponse(Task task) {
        return new TaskResponse(
                task.getId(),
                task.getTitle(),
                task.getDescription(),
                task.getPriority(),
                task.getStatus(),
                task.getCreatedAt(),
                task.getUpdatedAt(),
                task.getCompletedAt(),
                task.getVersion());
    }

    public TaskPageResponse toPageResponse(Page<Task> page, TaskSearchCriteria criteria) {
        List<TaskResponse> content = page.getContent().stream().map(this::toResponse).toList();
        TaskPageResponse.PageMetadata metadata = new TaskPageResponse.PageMetadata(
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
        TaskPageResponse.AppliedCriteria applied = new TaskPageResponse.AppliedCriteria(
                criteria.normalizedQuery(),
                List.copyOf(criteria.status()),
                List.copyOf(criteria.priority()));
        return new TaskPageResponse(content, metadata, applied);
    }
}
