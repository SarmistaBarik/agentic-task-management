package com.taskmanagement.common.error;

import java.util.Objects;

import com.taskmanagement.task.domain.Task;

/** An update was based on an out-of-date version (BR-15). Carries the latest saved task so the user can review it. */
public class TaskVersionConflictException extends RuntimeException {

    private final transient Task currentTask;

    public TaskVersionConflictException(Task currentTask, Long requestedVersion) {
        super("Version conflict on task " + currentTask.getId() + ": requested " + requestedVersion
                + ", current " + currentTask.getVersion());
        this.currentTask = Objects.requireNonNull(currentTask, "currentTask");
    }

    public Task getCurrentTask() {
        return currentTask;
    }
}
