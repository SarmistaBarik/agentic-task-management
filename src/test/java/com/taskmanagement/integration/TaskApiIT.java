package com.taskmanagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.taskmanagement.support.MutableClock;
import com.taskmanagement.user.domain.UserAccount;
import com.taskmanagement.user.repository.UserAccountRepository;

/** Full stack: real HTTP Basic security, service, JPA and H2 (PostgreSQL mode). Runs with Failsafe (mvn verify). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskApiIT {

    private static final Instant START = Instant.parse("2026-12-18T09:00:00.000Z");
    private static final String PASSWORD = "correct-horse";

    @TestConfiguration
    static class ClockTestConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(START);
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private MutableClock clock;
    @Autowired
    private UserAccountRepository userAccountRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private RequestPostProcessor alice;
    private RequestPostProcessor bob;

    @BeforeEach
    void setUp() {
        clock.setInstant(START);
        alice = httpBasic(createUser("alice"), PASSWORD);
        bob = httpBasic(createUser("bob"), PASSWORD);
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM task");
        jdbcTemplate.update("DELETE FROM user_account");
    }

    private String createUser(String prefix) {
        String username = prefix + "-" + UUID.randomUUID();
        userAccountRepository.save(new UserAccount(username, passwordEncoder.encode(PASSWORD), START));
        return username;
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode createTask(RequestPostProcessor user, String body) throws Exception {
        return json(mockMvc.perform(post("/api/v1/tasks").with(user)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private String updateBody(String title, String priority, String status, long version) {
        return "{\"title\":\"" + title + "\",\"priority\":\"" + priority + "\",\"status\":\"" + status
                + "\",\"version\":" + version + "}";
    }

    private int taskCount() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM task", Integer.class);
        return count == null ? 0 : count;
    }

    @Test
    @DisplayName("US-01..US-06 lifecycle: create -> get -> update -> list -> delete -> get 404")
    void lifecycle() throws Exception {
        JsonNode created = createTask(alice, """
                {"title":"  Prepare quarterly report ","description":"Include the invoice summary.","priority":"HIGH"}""");
        long id = created.get("id").asLong();
        assertThat(created.get("title").asText()).isEqualTo("Prepare quarterly report");
        assertThat(created.get("status").asText()).isEqualTo("TODO");
        assertThat(created.get("createdAt").asText()).isEqualTo("2026-12-18T09:00:00.000Z");
        assertThat(created.get("version").asLong()).isZero();

        mockMvc.perform(get("/api/v1/tasks/" + id).with(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Include the invoice summary."));

        clock.advance(Duration.ofMinutes(5));
        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Prepare Q4 report", "LOW", "IN_PROGRESS", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Prepare Q4 report"))
                .andExpect(jsonPath("$.priority").value("LOW"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.description").isEmpty())
                .andExpect(jsonPath("$.updatedAt").value("2026-12-18T09:05:00.000Z"))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(get("/api/v1/tasks").with(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(id));

        mockMvc.perform(delete("/api/v1/tasks/" + id).with(alice)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/tasks/" + id).with(alice))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        mockMvc.perform(delete("/api/v1/tasks/" + id).with(alice)).andExpect(status().isNotFound());
        assertThat(taskCount()).isZero();
    }

    @Test
    @DisplayName("AC-10.1 / AC-10.2 / BR-20 another user's task is invisible and refused with an identical 404")
    void accessControl() throws Exception {
        long id = createTask(alice, "{\"title\":\"Alice secret report\"}").get("id").asLong();

        mockMvc.perform(get("/api/v1/tasks").with(bob).param("q", "secret").param("status", "TODO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));
        String bobGet = mockMvc.perform(get("/api/v1/tasks/" + id).with(bob))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        mockMvc.perform(put("/api/v1/tasks/" + id).with(bob).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Hacked", "LOW", "TODO", 0)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/tasks/" + id).with(bob)).andExpect(status().isNotFound());
        String genuine404 = mockMvc.perform(get("/api/v1/tasks/999999").with(bob))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();

        assertThat(bobGet).doesNotContain("Alice secret report")
                .isEqualTo(genuine404.replace("/999999", "/" + id));
        mockMvc.perform(get("/api/v1/tasks/" + id).with(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Alice secret report"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    @DisplayName("AC-10.3 no credentials or a wrong password -> 401 on every endpoint; health is public")
    void authentication() throws Exception {
        long id = createTask(alice, "{\"title\":\"T\"}").get("id").asLong();
        RequestPostProcessor wrongPassword = httpBasic("nobody", "wrong");

        for (RequestPostProcessor credentials : List.of(wrongPassword, (RequestPostProcessor) request -> request)) {
            mockMvc.perform(get("/api/v1/tasks").with(credentials)).andExpect(status().isUnauthorized())
                    .andExpect(header().exists("WWW-Authenticate"))
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mockMvc.perform(get("/api/v1/tasks/" + id).with(credentials)).andExpect(status().isUnauthorized());
            mockMvc.perform(post("/api/v1/tasks").with(credentials).header("Idempotency-Key", "k")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"T\"}"))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(put("/api/v1/tasks/" + id).with(credentials).contentType(MediaType.APPLICATION_JSON)
                    .content(updateBody("X", "LOW", "TODO", 0))).andExpect(status().isUnauthorized());
            mockMvc.perform(delete("/api/v1/tasks/" + id).with(credentials)).andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/users/me").with(credentials)).andExpect(status().isUnauthorized());
        }
        assertThat(taskCount()).isEqualTo(1);

        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/api/v1/users/me").with(alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$.username").isNotEmpty());
    }

    @Test
    @DisplayName("AC-02.5 / BR-15 / A-03 stale update -> 409 with currentTask; resubmitting with new version succeeds")
    void concurrentEditConflict() throws Exception {
        long id = createTask(alice, "{\"title\":\"Original\"}").get("id").asLong();

        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Session one", "MEDIUM", "TODO", 0)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Session two", "HIGH", "TODO", 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TASK_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.currentTask.title").value("Session one"))
                .andExpect(jsonPath("$.currentTask.version").value(1));

        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Session two", "HIGH", "TODO", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Session two"))
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    @DisplayName("AC-02.4 updating a task deleted in another session -> 404 and nothing is created")
    void updateDeletedTask() throws Exception {
        long id = createTask(alice, "{\"title\":\"Doomed\"}").get("id").asLong();
        mockMvc.perform(delete("/api/v1/tasks/" + id).with(alice)).andExpect(status().isNoContent());

        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Revived", "LOW", "TODO", 0)))
                .andExpect(status().isNotFound());
        assertThat(taskCount()).isZero();
    }

    @Test
    @DisplayName("AC-02.2 clearing the title is rejected and the stored title is unchanged")
    void blankTitleKeepsOriginal() throws Exception {
        long id = createTask(alice, "{\"title\":\"Keep me\"}").get("id").asLong();

        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("  ", "LOW", "TODO", 0)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/tasks/" + id).with(alice))
                .andExpect(jsonPath("$.title").value("Keep me"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    @DisplayName("AC-01.9 / BR-21 same Idempotency-Key posted twice sequentially -> one task, second is a replay")
    void idempotentSequential() throws Exception {
        String key = UUID.randomUUID().toString();
        String first = mockMvc.perform(post("/api/v1/tasks").with(alice).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Once\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String second = mockMvc.perform(post("/api/v1/tasks").with(alice).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Different body\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        assertThat(taskCount()).isEqualTo(1);

        // The same key used by a different user is a different task (keys are scoped per user).
        mockMvc.perform(post("/api/v1/tasks").with(bob).header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Bob's\"}"))
                .andExpect(status().isCreated());
        assertThat(taskCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("AC-01.9 / BR-21 two simultaneous identical creates -> one row, one 201 and one 200")
    void idempotentConcurrent() throws Exception {
        String key = UUID.randomUUID().toString();
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> request = () -> {
            start.await();
            return mockMvc.perform(post("/api/v1/tasks").with(alice).header("Idempotency-Key", key)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Double click\"}"))
                    .andReturn().getResponse().getStatus();
        };
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            futures.add(executor.submit(request));
            futures.add(executor.submit(request));
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }
            assertThat(statuses).containsExactlyInAnyOrder(201, 200);
        } finally {
            executor.shutdownNow();
        }
        assertThat(taskCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-01.8 / AC-05.2 / AC-05.3 completion time set on create, cleared on reopen, set again on complete")
    void completionTimestamps() throws Exception {
        JsonNode created = createTask(alice, "{\"title\":\"Done already\",\"status\":\"COMPLETED\"}");
        long id = created.get("id").asLong();
        assertThat(created.get("completedAt").asText()).isEqualTo(created.get("createdAt").asText());

        clock.advance(Duration.ofMinutes(1));
        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Done already", "MEDIUM", "TODO", 0)))
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.completedAt").isEmpty());

        clock.advance(Duration.ofMinutes(1));
        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Done already", "MEDIUM", "IN_PROGRESS", 1)))
                .andExpect(jsonPath("$.completedAt").isEmpty());

        clock.advance(Duration.ofMinutes(1));
        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("Done already", "MEDIUM", "COMPLETED", 2)))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.completedAt").value("2026-12-18T09:03:00.000Z"));
    }

    @Test
    @DisplayName("AC-02.7 no-change PUT after time passes keeps updatedAt and version")
    void noChangeUpdate() throws Exception {
        long id = createTask(alice, "{\"title\":\"Stable\",\"description\":\"Same\"}").get("id").asLong();

        clock.advance(Duration.ofHours(1));
        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\" Stable \",\"description\":\"Same\",\"priority\":\"MEDIUM\","
                                + "\"status\":\"TODO\",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedAt").value("2026-12-18T09:00:00.000Z"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    @DisplayName("AC-09.1 / AC-09.2 / AC-03.2 / AC-08.6 search + filter + paging; deleted and changed tasks drop out")
    void searchAndFilter() throws Exception {
        createTask(alice, "{\"title\":\"Quarterly report\",\"priority\":\"HIGH\"}");
        clock.advance(Duration.ofSeconds(1));
        long lowReport = createTask(alice, "{\"title\":\"Weekly report\",\"priority\":\"LOW\"}").get("id").asLong();
        clock.advance(Duration.ofSeconds(1));
        long highOther = createTask(alice, "{\"title\":\"Call supplier\",\"priority\":\"HIGH\"}").get("id").asLong();
        clock.advance(Duration.ofSeconds(1));
        createTask(alice, "{\"title\":\"Annual report\",\"description\":\"for the board\",\"priority\":\"HIGH\","
                + "\"status\":\"COMPLETED\"}");

        mockMvc.perform(get("/api/v1/tasks").with(alice).param("q", "REPORT").param("priority", "HIGH"))
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].title").value("Annual report"))
                .andExpect(jsonPath("$.content[1].title").value("Quarterly report"))
                .andExpect(jsonPath("$.criteria.q").value("REPORT"));

        mockMvc.perform(get("/api/v1/tasks").with(alice).param("size", "3").param("page", "1"))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].title").value("Quarterly report"))
                .andExpect(jsonPath("$.page.totalElements").value(4))
                .andExpect(jsonPath("$.page.totalPages").value(2));

        // AC-08.6: a task changed so it no longer matches drops out of the filtered view on the next query.
        mockMvc.perform(put("/api/v1/tasks/" + highOther).with(alice).contentType(MediaType.APPLICATION_JSON)
                .content(updateBody("Call supplier", "HIGH", "COMPLETED", 0))).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/tasks").with(alice).param("status", "TODO"))
                .andExpect(jsonPath("$.content", hasSize(2)));

        // AC-03.2: a deleted task is absent from list, search and filter results.
        mockMvc.perform(delete("/api/v1/tasks/" + lowReport).with(alice)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/tasks").with(alice).param("q", "weekly")).andExpect(jsonPath("$.content", hasSize(0)));
        mockMvc.perform(get("/api/v1/tasks").with(alice).param("priority", "LOW")).andExpect(jsonPath("$.content", hasSize(0)));

        // AC-09.2: clearing everything = calling without criteria.
        mockMvc.perform(get("/api/v1/tasks").with(alice)).andExpect(jsonPath("$.content", hasSize(3)));
    }

    @Test
    @DisplayName("EC-04 / NFR-06 markup and Unicode are stored and returned verbatim")
    void verbatimText() throws Exception {
        JsonNode created = createTask(alice,
                "{\"title\":\"<script>alert(1)</script> \uD83D\uDE00 日本語\",\"description\":\"  keep  spacing  \"}");

        mockMvc.perform(get("/api/v1/tasks/" + created.get("id").asLong()).with(alice))
                .andExpect(jsonPath("$.title").value("<script>alert(1)</script> \uD83D\uDE00 日本語"))
                .andExpect(jsonPath("$.description").value("  keep  spacing  "));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("NFR-08 / A-17 logs for 404 and 409 contain ids but never task text")
    void logsContainNoTaskText(CapturedOutput output) throws Exception {
        String secret = "Confidential merger plan";
        long id = createTask(alice, "{\"title\":\"" + secret + "\",\"description\":\"" + secret + "\"}")
                .get("id").asLong();

        mockMvc.perform(get("/api/v1/tasks/" + id).with(bob)).andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/tasks/" + id).with(alice).contentType(MediaType.APPLICATION_JSON)
                .content(updateBody(secret, "HIGH", "TODO", 7))).andExpect(status().isConflict());

        assertThat(output.getAll()).contains("Task " + id + " not found").doesNotContain(secret);
    }
}
