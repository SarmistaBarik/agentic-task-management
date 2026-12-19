package com.taskmanagement.task.domain;

import java.time.Instant;
import java.util.Objects;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A user's task. Enforces the invariants that belong to the task itself: one priority, one status, and the
 * completion-time behaviour of BR-13. Time is always passed in; the entity never reads a clock.
 */
@Entity
@Table(name = "task")
public class Task {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private Long ownerId;

    @Column(name = "title", nullable = false, length = 400)
    private String title;

    @Column(name = "description", length = 10000)
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "priority", nullable = false, length = 20)
    private TaskPriority priority;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private TaskStatus status;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(name = "completed_at")
    private Instant completedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 64)
    private String idempotencyKey;

    /** Required by JPA. */
    protected Task() {
    }

    private Task(Long ownerId, String title, String description, TaskPriority priority, TaskStatus status,
                 String idempotencyKey, Instant now) {
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.title = requireTitle(title);
        this.description = description;
        this.priority = Objects.requireNonNull(priority, "priority");
        this.status = Objects.requireNonNull(status, "status");
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        this.createdAt = Objects.requireNonNull(now, "now");
        this.updatedAt = now;
        this.completedAt = status == TaskStatus.COMPLETED ? now : null;
    }

    /**
     * Creates a new task. {@code createdAt = updatedAt = now}; {@code completedAt = now} only when created as
     * COMPLETED (BR-09, BR-13).
     */
    public static Task create(Long ownerId, String title, String description, TaskPriority priority,
                              TaskStatus status, String idempotencyKey, Instant now) {
        return new Task(ownerId, title, description, priority, status, idempotencyKey, now);
    }

    /**
     * Applies an edit of the four editable values.
     *
     * @return {@code false} when every value equals the stored one; nothing is touched in that case (BR-12)
     */
    public boolean applyEdit(String newTitle, String newDescription, TaskPriority newPriority,
                             TaskStatus newStatus, Instant now) {
        requireTitle(newTitle);
        Objects.requireNonNull(newPriority, "priority");
        Objects.requireNonNull(newStatus, "status");
        Objects.requireNonNull(now, "now");

        boolean changed = !title.equals(newTitle)
                || !Objects.equals(description, newDescription)
                || priority != newPriority
                || status != newStatus;
        if (!changed) {
            return false;
        }
        if (status != TaskStatus.COMPLETED && newStatus == TaskStatus.COMPLETED) {
            completedAt = now;
        } else if (status == TaskStatus.COMPLETED && newStatus != TaskStatus.COMPLETED) {
            completedAt = null;
        }
        title = newTitle;
        description = newDescription;
        priority = newPriority;
        status = newStatus;
        updatedAt = now;
        return true;
    }

    /** BR-03: a task always has a title with at least one non-whitespace character. */
    private static String requireTitle(String title) {
        Objects.requireNonNull(title, "title");
        if (title.isBlank()) {
            throw new IllegalArgumentException("title must not be blank");
        }
        return title;
    }

    public Long getId() {
        return id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public TaskPriority getPriority() {
        return priority;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Long getVersion() {
        return version;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }
}
