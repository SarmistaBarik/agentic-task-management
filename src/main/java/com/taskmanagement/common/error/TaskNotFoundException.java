package com.taskmanagement.common.error;

/**
 * The task does not exist, was deleted, or belongs to another user. All three cases are reported identically (A-12).
 * The message is for logs only (ids, never task text); it is not returned to clients.
 */
public class TaskNotFoundException extends RuntimeException {

    private final Long taskId;

    public TaskNotFoundException(Long taskId, Long userId) {
        super("Task " + taskId + " not found for user " + userId);
        this.taskId = taskId;
    }

    public Long getTaskId() {
        return taskId;
    }
}
