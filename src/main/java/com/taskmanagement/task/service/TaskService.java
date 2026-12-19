package com.taskmanagement.task.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.taskmanagement.common.error.TaskNotFoundException;
import com.taskmanagement.common.error.TaskVersionConflictException;
import com.taskmanagement.task.api.dto.CreateTaskRequest;
import com.taskmanagement.task.api.dto.TaskSearchCriteria;
import com.taskmanagement.task.api.dto.UpdateTaskRequest;
import com.taskmanagement.task.domain.Task;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;
import com.taskmanagement.task.repository.TaskRepository;
import com.taskmanagement.task.repository.TaskSpecifications;
import com.taskmanagement.user.security.CurrentUserProvider;

/**
 * All task use cases. Owns transactions, ownership scoping, input normalisation, idempotent create, version check
 * and no-change detection. The owner is always taken from {@link CurrentUserProvider}.
 *
 * <p>Create, update and delete use programmatic transactions: when the write fails at flush (unique idempotency key
 * race, optimistic-lock race) the failed transaction is rolled back and the recovery read runs in a fresh transaction,
 * as design §2.4 step 4 and §2.5 step 2.3 require. Do not annotate these three methods with {@code @Transactional}:
 * an outer transaction would be marked rollback-only and the recovery read would fail.
 */
@Service
public class TaskService {

    static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final TaskRepository taskRepository;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;
    private final TransactionTemplate writeTransaction;
    private final TransactionTemplate readTransaction;

    public TaskService(TaskRepository taskRepository, CurrentUserProvider currentUserProvider, Clock clock,
                       PlatformTransactionManager transactionManager) {
        this.taskRepository = taskRepository;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
    }

    public CreateResult create(CreateTaskRequest request, String idempotencyKey) {
        Long ownerId = currentUserProvider.currentUserId();
        try {
            return writeTransaction.execute(status -> taskRepository
                    .findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey)
                    .map(CreateResult::replayed)
                    .orElseGet(() -> CreateResult.created(taskRepository.saveAndFlush(newTask(request, ownerId, idempotencyKey)))));
        } catch (DataIntegrityViolationException ex) {
            // Two identical requests raced; the unique (owner_id, idempotency_key) constraint rejected the second.
            Optional<Task> existing = readTransaction.execute(
                    status -> taskRepository.findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey));
            return existing.map(CreateResult::replayed).orElseThrow(() -> ex);
        }
    }

    @Transactional(readOnly = true)
    public Task get(Long id) {
        Long ownerId = currentUserProvider.currentUserId();
        return findOwned(id, ownerId);
    }

    @Transactional(readOnly = true)
    public Page<Task> search(TaskSearchCriteria criteria) {
        Long ownerId = currentUserProvider.currentUserId();
        Specification<Task> specification = Specification.allOf(List.of(
                TaskSpecifications.ownedBy(ownerId),
                TaskSpecifications.textContains(criteria.normalizedQuery()),
                TaskSpecifications.statusIn(criteria.status()),
                TaskSpecifications.priorityIn(criteria.priority())));
        Pageable pageable = PageRequest.of(criteria.page(), criteria.size(), NEWEST_FIRST);
        return taskRepository.findAll(specification, pageable);
    }

    public Task update(Long id, UpdateTaskRequest request) {
        Long ownerId = currentUserProvider.currentUserId();
        try {
            return writeTransaction.execute(status -> applyUpdate(id, ownerId, request));
        } catch (OptimisticLockingFailureException ex) {
            // A concurrent change slipped in between load and flush: gone => 404, still there => 409.
            Task current = readTransaction.execute(status -> findOwned(id, ownerId));
            throw new TaskVersionConflictException(current, request.version());
        }
    }

    public void delete(Long id) {
        Long ownerId = currentUserProvider.currentUserId();
        try {
            writeTransaction.executeWithoutResult(status -> {
                taskRepository.delete(findOwned(id, ownerId));
                // Flush inside the transaction so a concurrent delete or update surfaces here, not at commit.
                taskRepository.flush();
            });
        } catch (OptimisticLockingFailureException ex) {
            // Gone => already deleted elsewhere, 404 (AC-03.4). Still there => changed elsewhere, 409 (BR-15).
            Task current = readTransaction.execute(status -> findOwned(id, ownerId));
            throw new TaskVersionConflictException(current, null);
        }
    }

    private Task applyUpdate(Long id, Long ownerId, UpdateTaskRequest request) {
        Task task = findOwned(id, ownerId);
        if (!task.getVersion().equals(request.version())) {
            throw new TaskVersionConflictException(task, request.version());
        }
        boolean changed = task.applyEdit(
                normalizeTitle(request.title()),
                normalizeDescription(request.description()),
                request.priority(),
                request.status(),
                now());
        return changed ? taskRepository.saveAndFlush(task) : task;
    }

    private Task newTask(CreateTaskRequest request, Long ownerId, String idempotencyKey) {
        TaskPriority priority = request.priority() != null ? request.priority() : TaskPriority.MEDIUM;
        TaskStatus status = request.status() != null ? request.status() : TaskStatus.TODO;
        return Task.create(ownerId, normalizeTitle(request.title()), normalizeDescription(request.description()),
                priority, status, idempotencyKey, now());
    }

    private Task findOwned(Long id, Long ownerId) {
        return taskRepository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new TaskNotFoundException(id, ownerId));
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.MILLIS);
    }

    private static String normalizeTitle(String title) {
        return title.strip();
    }

    /** Description is not trimmed, but empty or whitespace-only means "no description" (A-06). */
    private static String normalizeDescription(String description) {
        return description == null || description.isBlank() ? null : description;
    }
}
