package com.taskmanagement.task.repository;

import static com.taskmanagement.support.TaskTestDataBuilder.aTask;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.taskmanagement.task.domain.Task;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;
import com.taskmanagement.user.domain.UserAccount;


@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class TaskRepositoryTest {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    private static final Instant T0 = Instant.parse("2026-12-18T09:00:00.000Z");

    @Autowired
    private TaskRepository taskRepository;
    @Autowired
    private TestEntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long alice;
    private Long bob;

    @BeforeEach
    void setUp() {
        alice = entityManager.persist(new UserAccount("alice-" + System.nanoTime(), "{noop}x", T0)).getId();
        bob = entityManager.persist(new UserAccount("bob-" + System.nanoTime(), "{noop}x", T0)).getId();
    }

    private Task save(Task task) {
        return taskRepository.saveAndFlush(task);
    }

    private List<String> titles(Specification<Task> specification) {
        return taskRepository.findAll(Specification.allOf(TaskSpecifications.ownedBy(alice), specification), NEWEST_FIRST)
                .stream().map(Task::getTitle).toList();
    }

    @Test
    @DisplayName("Flyway schema matches entities (ddl-auto=validate) and a task round-trips with version 0")
    void schemaAndRoundTrip() {
        Task saved = save(aTask().withOwnerId(alice).withTitle("Round trip").withStatus(TaskStatus.COMPLETED).build());
        entityManager.clear();

        Task loaded = taskRepository.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getVersion()).isZero();
        assertThat(loaded.getCreatedAt()).isEqualTo(saved.getCreatedAt());
        assertThat(loaded.getCompletedAt()).isEqualTo(saved.getCreatedAt());
    }

    @Test
    @DisplayName("BR-20 findByIdAndOwnerId returns empty for another owner's task")
    void ownerScoping() {
        Task task = save(aTask().withOwnerId(alice).build());

        assertThat(taskRepository.findByIdAndOwnerId(task.getId(), alice)).isPresent();
        assertThat(taskRepository.findByIdAndOwnerId(task.getId(), bob)).isEmpty();
    }

    @Test
    @DisplayName("BR-21 findByOwnerIdAndIdempotencyKey is owner scoped")
    void idempotencyLookup() {
        save(aTask().withOwnerId(alice).withIdempotencyKey("k1").build());

        assertThat(taskRepository.findByOwnerIdAndIdempotencyKey(alice, "k1")).isPresent();
        assertThat(taskRepository.findByOwnerIdAndIdempotencyKey(bob, "k1")).isEmpty();
    }

    @Test
    @DisplayName("BR-16 / AC-07.1-07.3, 07.8, 07.9 text search: partial, case-insensitive, description, phrase, accents")
    void textSearch() {
        save(aTask().withOwnerId(alice).withTitle("Prepare quarterly report").build());
        save(aTask().withOwnerId(alice).withTitle("Pay bills").withDescription("Check the invoice total").build());
        save(aTask().withOwnerId(alice).withTitle("Café meeting").build());
        save(aTask().withOwnerId(alice).withTitle("No description").build());
        save(aTask().withOwnerId(bob).withTitle("Bob quarterly report").build());

        assertThat(titles(TaskSpecifications.textContains("quarterly"))).containsExactly("Prepare quarterly report");
        assertThat(titles(TaskSpecifications.textContains("QUARTERLY"))).containsExactly("Prepare quarterly report");
        assertThat(titles(TaskSpecifications.textContains("invoice"))).containsExactly("Pay bills");
        assertThat(titles(TaskSpecifications.textContains("quarterly report"))).containsExactly("Prepare quarterly report");
        assertThat(titles(TaskSpecifications.textContains("report quarterly"))).isEmpty();
        assertThat(titles(TaskSpecifications.textContains("cafe"))).isEmpty();
        assertThat(titles(TaskSpecifications.textContains("café"))).containsExactly("Café meeting");
        assertThat(titles(TaskSpecifications.textContains("zzzz"))).isEmpty();
    }

    @Test
    @DisplayName("AC-07.5 / BR-17 blank search text means no restriction")
    void blankSearch() {
        save(aTask().withOwnerId(alice).withTitle("A").build());
        save(aTask().withOwnerId(alice).withTitle("B").build());

        assertThat(titles(TaskSpecifications.textContains("   "))).hasSize(2);
        assertThat(titles(TaskSpecifications.textContains(null))).hasSize(2);
    }

    @Test
    @DisplayName("AC-07.6 / EC-21 %, _, \\, *, \" and & are matched literally")
    void specialCharactersLiteral() {
        save(aTask().withOwnerId(alice).withTitle("100% done").build());
        save(aTask().withOwnerId(alice).withTitle("1000 done").build());
        save(aTask().withOwnerId(alice).withTitle("snake_case").build());
        save(aTask().withOwnerId(alice).withTitle("snakeXcase").build());
        save(aTask().withOwnerId(alice).withTitle("path c:\\temp").build());
        save(aTask().withOwnerId(alice).withTitle("R&D \"quoted\" *star*").build());

        assertThat(titles(TaskSpecifications.textContains("0%"))).containsExactly("100% done");
        assertThat(titles(TaskSpecifications.textContains("e_c"))).containsExactly("snake_case");
        assertThat(titles(TaskSpecifications.textContains("c:\\t"))).containsExactly("path c:\\temp");
        assertThat(titles(TaskSpecifications.textContains("r&d \"quoted\" *star*"))).containsExactly("R&D \"quoted\" *star*");
        assertThat(titles(TaskSpecifications.textContains("%"))).containsExactly("100% done");
    }

    @Test
    @DisplayName("AC-08.1-08.4 / BR-18 filters: OR within a filter, AND across; all values = no filter")
    void filters() {
        save(aTask().withOwnerId(alice).withTitle("todo-high").withStatus(TaskStatus.TODO).withPriority(TaskPriority.HIGH).build());
        save(aTask().withOwnerId(alice).withTitle("todo-low").withStatus(TaskStatus.TODO).withPriority(TaskPriority.LOW).build());
        save(aTask().withOwnerId(alice).withTitle("progress-high").withStatus(TaskStatus.IN_PROGRESS).withPriority(TaskPriority.HIGH).build());
        save(aTask().withOwnerId(alice).withTitle("done-medium").withStatus(TaskStatus.COMPLETED).withPriority(TaskPriority.MEDIUM).build());

        assertThat(titles(TaskSpecifications.statusIn(Set.of(TaskStatus.IN_PROGRESS)))).containsExactly("progress-high");
        assertThat(titles(TaskSpecifications.priorityIn(Set.of(TaskPriority.HIGH))))
                .containsExactlyInAnyOrder("todo-high", "progress-high");
        assertThat(titles(Specification.allOf(TaskSpecifications.statusIn(Set.of(TaskStatus.TODO)),
                TaskSpecifications.priorityIn(Set.of(TaskPriority.HIGH))))).containsExactly("todo-high");
        assertThat(titles(TaskSpecifications.statusIn(Set.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS))))
                .containsExactlyInAnyOrder("todo-high", "todo-low", "progress-high");
        assertThat(titles(TaskSpecifications.statusIn(Set.of(TaskStatus.values())))).hasSize(4);
        assertThat(titles(TaskSpecifications.statusIn(Set.of()))).hasSize(4);
        assertThat(titles(TaskSpecifications.priorityIn(null))).hasSize(4);
        assertThat(titles(Specification.allOf(TaskSpecifications.textContains("high"),
                TaskSpecifications.statusIn(Set.of(TaskStatus.TODO))))).containsExactly("todo-high");
    }

    @Test
    @DisplayName("AC-06.1 / AC-06.3 newest first, including COMPLETED; equal createdAt ordered by id DESC")
    void ordering() {
        Task older = save(aTask().withOwnerId(alice).withTitle("older").createdAt(T0).build());
        Task sameTime1 = save(aTask().withOwnerId(alice).withTitle("same-1").createdAt(T0.plusSeconds(60)).build());
        Task sameTime2 = save(aTask().withOwnerId(alice).withTitle("same-2").withStatus(TaskStatus.COMPLETED)
                .createdAt(T0.plusSeconds(60)).build());

        assertThat(sameTime2.getId()).isGreaterThan(sameTime1.getId()).isGreaterThan(older.getId());
        assertThat(titles(TaskSpecifications.statusIn(null))).containsExactly("same-2", "same-1", "older");
    }

    @Test
    @DisplayName("EC-28 pagination returns correct page contents and totals")
    void pagination() {
        for (int i = 0; i < 5; i++) {
            save(aTask().withOwnerId(alice).withTitle("t" + i).createdAt(T0.plusSeconds(i)).build());
        }

        Page<Task> page = taskRepository.findAll(TaskSpecifications.ownedBy(alice), PageRequest.of(1, 2, NEWEST_FIRST));

        assertThat(page.getTotalElements()).isEqualTo(5);
        assertThat(page.getTotalPages()).isEqualTo(3);
        assertThat(page.getContent()).extracting(Task::getTitle).containsExactly("t2", "t1");
    }

    @Test
    @DisplayName("NFR-06 CHECK constraints reject invalid priority, status and completed_at combinations")
    void checkConstraints() {
        String insert = "INSERT INTO task (owner_id, title, priority, status, created_at, updated_at, completed_at, "
                + "version, idempotency_key) VALUES (?, 'T', ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, 0, ?)";

        assertThatThrownBy(() -> jdbcTemplate.update(insert, alice, "URGENT", "TODO", null, "c1"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(insert, alice, "LOW", "DONE", null, "c2"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(insert, alice, "LOW", "COMPLETED", null, "c3"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(insert, alice, "LOW", "TODO", java.sql.Timestamp.from(T0), "c4"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbcTemplate.update(insert, alice, "LOW", "TODO", null, "c5")).isEqualTo(1);
    }

    @Test
    @DisplayName("BR-03 / M-1 CHECK constraint rejects an empty title saved by any path")
    void emptyTitleRejected() {
        String insert = "INSERT INTO task (owner_id, title, priority, status, created_at, updated_at, "
                + "version, idempotency_key) VALUES (?, ?, 'LOW', 'TODO', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, ?)";

        assertThatThrownBy(() -> jdbcTemplate.update(insert, alice, "", "e1"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbcTemplate.update(insert, alice, "T", "e2")).isEqualTo(1);
    }

    @Test
    @DisplayName("BR-21 / BR-06 duplicate (owner, key) rejected; same key for another owner and duplicate titles allowed")
    void uniqueConstraints() {
        save(aTask().withOwnerId(alice).withTitle("Same title").withIdempotencyKey("dup").build());
        save(aTask().withOwnerId(bob).withTitle("Same title").withIdempotencyKey("dup").build());
        save(aTask().withOwnerId(alice).withTitle("Same title").withIdempotencyKey("other").build());

        assertThatThrownBy(() -> save(aTask().withOwnerId(alice).withIdempotencyKey("dup").build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("EC-03 / NFR-06 200 emoji and non-Latin text round-trip unchanged")
    void unicodeRoundTrip() {
        String emojiTitle = "\uD83D\uDE00".repeat(200);
        String description = "日本語のテキスト – Ελληνικά – عربى – <script>alert(1)</script>";
        Task saved = save(aTask().withOwnerId(alice).withTitle(emojiTitle).withDescription(description).build());
        entityManager.clear();

        Task loaded = taskRepository.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getTitle()).isEqualTo(emojiTitle);
        assertThat(loaded.getDescription()).isEqualTo(description);
    }

    @Test
    @DisplayName("AC-02.7 a no-change flush does not bump the version; a real change does")
    void versionBumpsOnlyOnChange() {
        Task saved = save(aTask().withOwnerId(alice).withTitle("Stable").build());
        entityManager.clear();

        Task loaded = taskRepository.findById(saved.getId()).orElseThrow();
        assertThat(loaded.applyEdit("Stable", null, TaskPriority.MEDIUM, TaskStatus.TODO, T0.plusSeconds(5))).isFalse();
        entityManager.flush();
        entityManager.clear();
        assertThat(taskRepository.findById(saved.getId()).orElseThrow().getVersion()).isZero();

        Task again = taskRepository.findById(saved.getId()).orElseThrow();
        assertThat(again.applyEdit("Changed", null, TaskPriority.MEDIUM, TaskStatus.TODO, T0.plusSeconds(5))).isTrue();
        entityManager.flush();
        entityManager.clear();
        assertThat(taskRepository.findById(saved.getId()).orElseThrow().getVersion()).isEqualTo(1L);
    }
}
