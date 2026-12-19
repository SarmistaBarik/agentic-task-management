package com.taskmanagement.task.service;

import static com.taskmanagement.support.TaskTestDataBuilder.aTask;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;

import com.taskmanagement.common.error.TaskNotFoundException;
import com.taskmanagement.common.error.TaskVersionConflictException;
import com.taskmanagement.task.api.dto.CreateTaskRequest;
import com.taskmanagement.task.api.dto.TaskSearchCriteria;
import com.taskmanagement.task.api.dto.UpdateTaskRequest;
import com.taskmanagement.task.domain.Task;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;
import com.taskmanagement.task.repository.TaskRepository;
import com.taskmanagement.user.security.CurrentUserProvider;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    private static final Long OWNER_ID = 7L;
    private static final Instant NOW = Instant.parse("2026-12-18T12:00:00.123456Z");
    private static final Instant NOW_MILLIS = Instant.parse("2026-12-18T12:00:00.123Z");

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private CurrentUserProvider currentUserProvider;
    @Mock
    private PlatformTransactionManager transactionManager;

    private TaskService taskService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        taskService = new TaskService(taskRepository, currentUserProvider, clock, transactionManager);
        lenient().when(currentUserProvider.currentUserId()).thenReturn(OWNER_ID);
    }

    // ---------- create ----------

    @Test
    @DisplayName("BR-07 / BR-08 create applies defaults MEDIUM and TODO, trims title, uses current user and clock")
    void createAppliesDefaults() {
        when(taskRepository.findByOwnerIdAndIdempotencyKey(OWNER_ID, "k1")).thenReturn(Optional.empty());
        when(taskRepository.saveAndFlush(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateResult result = taskService.create(new CreateTaskRequest("  Buy stationery ", null, null, null), "k1");

        assertThat(result.replayed()).isFalse();
        Task task = result.task();
        assertThat(task.getTitle()).isEqualTo("Buy stationery");
        assertThat(task.getPriority()).isEqualTo(TaskPriority.MEDIUM);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
        assertThat(task.getOwnerId()).isEqualTo(OWNER_ID);
        assertThat(task.getIdempotencyKey()).isEqualTo("k1");
        assertThat(task.getCreatedAt()).isEqualTo(NOW_MILLIS);
        assertThat(task.getUpdatedAt()).isEqualTo(NOW_MILLIS);
        assertThat(task.getCompletedAt()).isNull();
    }

    @Test
    @DisplayName("A-06 create stores a whitespace-only description as null; keeps other descriptions untrimmed")
    void createNormalisesDescription() {
        when(taskRepository.findByOwnerIdAndIdempotencyKey(eq(OWNER_ID), any())).thenReturn(Optional.empty());
        when(taskRepository.saveAndFlush(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        Task blank = taskService.create(new CreateTaskRequest("T", "   \n ", null, null), "k1").task();
        Task kept = taskService.create(new CreateTaskRequest("T", "  padded  ", null, null), "k2").task();

        assertThat(blank.getDescription()).isNull();
        assertThat(kept.getDescription()).isEqualTo("  padded  ");
    }

    @Test
    @DisplayName("AC-01.8 create with status COMPLETED records completedAt = createdAt")
    void createCompleted() {
        when(taskRepository.findByOwnerIdAndIdempotencyKey(OWNER_ID, "k1")).thenReturn(Optional.empty());
        when(taskRepository.saveAndFlush(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        Task task = taskService.create(
                new CreateTaskRequest("Done", null, TaskPriority.HIGH, TaskStatus.COMPLETED), "k1").task();

        assertThat(task.getPriority()).isEqualTo(TaskPriority.HIGH);
        assertThat(task.getCompletedAt()).isEqualTo(task.getCreatedAt());
    }

    @Test
    @DisplayName("BR-21 create with an existing idempotency key returns the original task without saving")
    void createReplay() {
        Task existing = aTask().withOwnerId(OWNER_ID).persisted(5L, 0L).build();
        when(taskRepository.findByOwnerIdAndIdempotencyKey(OWNER_ID, "k1")).thenReturn(Optional.of(existing));

        CreateResult result = taskService.create(new CreateTaskRequest("Different body", null, null, null), "k1");

        assertThat(result.replayed()).isTrue();
        assertThat(result.task()).isSameAs(existing);
        verify(taskRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("BR-21 create race: unique-constraint violation is resolved by re-reading and replaying")
    void createRace() {
        Task existing = aTask().withOwnerId(OWNER_ID).persisted(5L, 0L).build();
        when(taskRepository.findByOwnerIdAndIdempotencyKey(OWNER_ID, "k1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(taskRepository.saveAndFlush(any(Task.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        CreateResult result = taskService.create(new CreateTaskRequest("T", null, null, null), "k1");

        assertThat(result.replayed()).isTrue();
        assertThat(result.task()).isSameAs(existing);
    }

    @Test
    @DisplayName("Create: an integrity violation not caused by the idempotency key is rethrown")
    void createOtherIntegrityViolation() {
        when(taskRepository.findByOwnerIdAndIdempotencyKey(OWNER_ID, "k1")).thenReturn(Optional.empty());
        DataIntegrityViolationException failure = new DataIntegrityViolationException("other");
        when(taskRepository.saveAndFlush(any(Task.class))).thenThrow(failure);

        assertThatThrownBy(() -> taskService.create(new CreateTaskRequest("T", null, null, null), "k1"))
                .isSameAs(failure);
    }

    // ---------- get / delete ----------

    @Test
    @DisplayName("BR-20 get is scoped to the current user")
    void getScopedToOwner() {
        Task task = aTask().withOwnerId(OWNER_ID).persisted(3L, 0L).build();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID)).thenReturn(Optional.of(task));

        assertThat(taskService.get(3L)).isSameAs(task);
    }

    @Test
    @DisplayName("AC-10.2 get of a missing or another user's task throws TaskNotFoundException")
    void getNotFound() {
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.get(3L)).isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    @DisplayName("FR-12 delete removes the owned task")
    void deleteOwned() {
        Task task = aTask().withOwnerId(OWNER_ID).persisted(3L, 0L).build();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID)).thenReturn(Optional.of(task));

        taskService.delete(3L);

        verify(taskRepository).delete(task);
        verify(taskRepository).flush();
    }

    @Test
    @DisplayName("AC-03.4 / M-4 delete race, task already deleted elsewhere -> TaskNotFoundException (404)")
    void deleteRaceRowGone() {
        Task loaded = aTask().withOwnerId(OWNER_ID).persisted(3L, 1L).build();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID))
                .thenReturn(Optional.of(loaded))
                .thenReturn(Optional.empty());
        doThrow(new ObjectOptimisticLockingFailureException(Task.class, 3L)).when(taskRepository).flush();

        assertThatThrownBy(() -> taskService.delete(3L)).isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    @DisplayName("BR-15 / M-4 delete race, task changed elsewhere -> conflict carrying the latest task (409)")
    void deleteRaceRowChanged() {
        Task loaded = aTask().withOwnerId(OWNER_ID).persisted(3L, 1L).build();
        Task fresh = aTask().withOwnerId(OWNER_ID).persisted(3L, 2L).build();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID))
                .thenReturn(Optional.of(loaded))
                .thenReturn(Optional.of(fresh));
        doThrow(new ObjectOptimisticLockingFailureException(Task.class, 3L)).when(taskRepository).flush();

        assertThatThrownBy(() -> taskService.delete(3L))
                .isInstanceOfSatisfying(TaskVersionConflictException.class,
                        ex -> assertThat(ex.getCurrentTask()).isSameAs(fresh));
    }

    @Test
    @DisplayName("AC-03.4 deleting an already deleted task throws TaskNotFoundException")
    void deleteNotFound() {
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.delete(3L)).isInstanceOf(TaskNotFoundException.class);
        verify(taskRepository, never()).delete(any(Task.class));
    }

    // ---------- update ----------

    @Test
    @DisplayName("AC-02.1 update with changes trims the title, saves, and sets updatedAt")
    void updateWithChanges() {
        Task task = aTask().withOwnerId(OWNER_ID).withTitle("Old").persisted(3L, 2L).build();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID)).thenReturn(Optional.of(task));
        when(taskRepository.saveAndFlush(task)).thenReturn(task);

        Task updated = taskService.update(3L,
                new UpdateTaskRequest("  New  ", "desc", TaskPriority.HIGH, TaskStatus.IN_PROGRESS, 2L));

        assertThat(updated.getTitle()).isEqualTo("New");
        assertThat(updated.getDescription()).isEqualTo("desc");
        assertThat(updated.getUpdatedAt()).isEqualTo(NOW_MILLIS);
        verify(taskRepository).saveAndFlush(task);
    }

    @Test
    @DisplayName("AC-02.7 update with no actual change does not save and keeps updatedAt")
    void updateNoChange() {
        Task task = aTask().withOwnerId(OWNER_ID).withTitle("Same").persisted(3L, 2L).build();
        Instant before = task.getUpdatedAt();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID)).thenReturn(Optional.of(task));

        Task result = taskService.update(3L,
                new UpdateTaskRequest(" Same ", "  ", TaskPriority.MEDIUM, TaskStatus.TODO, 2L));

        assertThat(result.getUpdatedAt()).isEqualTo(before);
        verify(taskRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("BR-15 update with a stale version throws a conflict carrying the current task and saves nothing")
    void updateStaleVersion() {
        Task task = aTask().withOwnerId(OWNER_ID).persisted(3L, 4L).build();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID)).thenReturn(Optional.of(task));

        assertThatThrownBy(() -> taskService.update(3L,
                new UpdateTaskRequest("X", null, TaskPriority.HIGH, TaskStatus.TODO, 3L)))
                .isInstanceOfSatisfying(TaskVersionConflictException.class,
                        ex -> assertThat(ex.getCurrentTask()).isSameAs(task));
        verify(taskRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("AC-02.4 update of a missing task throws TaskNotFoundException")
    void updateNotFound() {
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.update(3L,
                new UpdateTaskRequest("X", null, TaskPriority.HIGH, TaskStatus.TODO, 0L)))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    @DisplayName("AC-02.5 optimistic-lock failure on flush, row still present -> conflict with fresh task")
    void updateRaceRowPresent() {
        Task loaded = aTask().withOwnerId(OWNER_ID).persisted(3L, 1L).build();
        Task fresh = aTask().withOwnerId(OWNER_ID).persisted(3L, 2L).build();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID))
                .thenReturn(Optional.of(loaded))
                .thenReturn(Optional.of(fresh));
        when(taskRepository.saveAndFlush(loaded))
                .thenThrow(new ObjectOptimisticLockingFailureException(Task.class, 3L));

        assertThatThrownBy(() -> taskService.update(3L,
                new UpdateTaskRequest("Changed", null, TaskPriority.HIGH, TaskStatus.TODO, 1L)))
                .isInstanceOfSatisfying(TaskVersionConflictException.class,
                        ex -> assertThat(ex.getCurrentTask()).isSameAs(fresh));
    }

    @Test
    @DisplayName("AC-02.4 optimistic-lock failure on flush, row gone -> TaskNotFoundException")
    void updateRaceRowGone() {
        Task loaded = aTask().withOwnerId(OWNER_ID).persisted(3L, 1L).build();
        when(taskRepository.findByIdAndOwnerId(3L, OWNER_ID))
                .thenReturn(Optional.of(loaded))
                .thenReturn(Optional.empty());
        when(taskRepository.saveAndFlush(loaded))
                .thenThrow(new ObjectOptimisticLockingFailureException(Task.class, 3L));

        assertThatThrownBy(() -> taskService.update(3L,
                new UpdateTaskRequest("Changed", null, TaskPriority.HIGH, TaskStatus.TODO, 1L)))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    @DisplayName("BR-20 every repository call uses the owner id from CurrentUserProvider")
    void ownerAlwaysFromProvider() {
        when(taskRepository.findByIdAndOwnerId(anyLong(), anyLong())).thenReturn(Optional.empty());
        ArgumentCaptor<Long> owner = ArgumentCaptor.forClass(Long.class);

        assertThatThrownBy(() -> taskService.get(1L)).isInstanceOf(TaskNotFoundException.class);
        assertThatThrownBy(() -> taskService.delete(2L)).isInstanceOf(TaskNotFoundException.class);
        assertThatThrownBy(() -> taskService.update(3L,
                new UpdateTaskRequest("X", null, TaskPriority.LOW, TaskStatus.TODO, 0L)))
                .isInstanceOf(TaskNotFoundException.class);

        verify(taskRepository, org.mockito.Mockito.times(3)).findByIdAndOwnerId(anyLong(), owner.capture());
        assertThat(owner.getAllValues()).containsOnly(OWNER_ID);
    }

    // ---------- search ----------

    @Test
    @DisplayName("BR-19 search uses the requested page and the fixed createdAt DESC, id DESC order")
    void searchFixedSort() {
        Page<Task> page = new PageImpl<>(List.of());
        when(taskRepository.findAll(org.mockito.ArgumentMatchers.<Specification<Task>>any(), any(Pageable.class)))
                .thenReturn(page);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);

        Page<Task> result = taskService.search(new TaskSearchCriteria("  report ",
                Set.of(TaskStatus.TODO), Set.of(TaskPriority.HIGH), 2, 50));

        assertThat(result).isSameAs(page);
        verify(taskRepository).findAll(org.mockito.ArgumentMatchers.<Specification<Task>>any(), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(50);
        assertThat(pageable.getValue().getSort()).isEqualTo(TaskService.NEWEST_FIRST);
        assertThat(TaskService.NEWEST_FIRST.toList())
                .extracting(order -> order.getProperty() + " " + order.getDirection())
                .containsExactly("createdAt DESC", "id DESC");
    }

    @Test
    @DisplayName("BR-17 blank search text is normalised to 'no search'; defaults page 0 size 20")
    void searchDefaults() {
        TaskSearchCriteria criteria = new TaskSearchCriteria("   ", null, null, null, null);

        assertThat(criteria.normalizedQuery()).isNull();
        assertThat(criteria.page()).isZero();
        assertThat(criteria.size()).isEqualTo(20);
        assertThat(criteria.status()).isEmpty();
        assertThat(criteria.priority()).isEmpty();
    }
}
