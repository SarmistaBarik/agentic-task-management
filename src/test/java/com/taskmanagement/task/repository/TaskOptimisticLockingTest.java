package com.taskmanagement.task.repository;

import static com.taskmanagement.support.TaskTestDataBuilder.aTask;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.taskmanagement.task.domain.Task;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;
import com.taskmanagement.user.domain.UserAccount;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.RollbackException;

/** Uses real, committed transactions in two independent EntityManagers, so it runs outside the test transaction. */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TaskOptimisticLockingTest {

    private static final Instant T0 = Instant.parse("2026-12-18T09:00:00.000Z");

    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("BR-15 / NFR-07 two sessions load the same row; the second commit fails with an optimistic lock")
    void secondCommitFails() {
        EntityManager setup = entityManagerFactory.createEntityManager();
        setup.getTransaction().begin();
        UserAccount owner = new UserAccount("lock-" + System.nanoTime(), "{noop}x", T0);
        setup.persist(owner);
        Task task = aTask().withOwnerId(owner.getId()).withTitle("Shared").build();
        setup.persist(task);
        setup.getTransaction().commit();
        setup.close();

        EntityManager first = entityManagerFactory.createEntityManager();
        EntityManager second = entityManagerFactory.createEntityManager();
        try {
            first.getTransaction().begin();
            second.getTransaction().begin();
            Task copy1 = first.find(Task.class, task.getId());
            Task copy2 = second.find(Task.class, task.getId());

            copy1.applyEdit("First", null, TaskPriority.MEDIUM, TaskStatus.TODO, T0.plusSeconds(1));
            first.getTransaction().commit();

            copy2.applyEdit("Second", null, TaskPriority.MEDIUM, TaskStatus.TODO, T0.plusSeconds(2));
            assertThatThrownBy(() -> second.getTransaction().commit())
                    .isInstanceOf(RollbackException.class)
                    .hasCauseInstanceOf(OptimisticLockException.class);
        } finally {
            first.close();
            second.close();
            jdbcTemplate.update("DELETE FROM task WHERE id = ?", task.getId());
            jdbcTemplate.update("DELETE FROM user_account WHERE id = ?", owner.getId());
        }
    }
}
