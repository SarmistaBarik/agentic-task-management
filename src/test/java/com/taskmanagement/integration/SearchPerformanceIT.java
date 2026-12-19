package com.taskmanagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.taskmanagement.user.domain.UserAccount;
import com.taskmanagement.user.repository.UserAccountRepository;

/**
 * NFR-04 / AC-06.5: list, filter and search for a user with 10,000 tasks must respond within 2 seconds.
 * Excluded by default; run with {@code mvn verify -Pperformance}. H2 results are indicative only (design T-01).
 */
@Tag("performance")
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SearchPerformanceIT {

    private static final int TASKS = 10_000;
    private static final long LIMIT_MILLIS = 2_000;
    private static final String[] PRIORITIES = {"LOW", "MEDIUM", "HIGH"};
    private static final String[] STATUSES = {"TODO", "IN_PROGRESS", "COMPLETED"};

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private UserAccountRepository userAccountRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private RequestPostProcessor user;

    @BeforeEach
    void seed() {
        Instant base = Instant.parse("2026-01-01T00:00:00Z");
        String username = "perf-" + UUID.randomUUID();
        Long ownerId = userAccountRepository.save(
                new UserAccount(username, passwordEncoder.encode("pw"), base)).getId();
        Long otherId = userAccountRepository.save(
                new UserAccount("other-" + UUID.randomUUID(), passwordEncoder.encode("pw"), base)).getId();
        user = httpBasic(username, "pw");

        String description = "Lorem ipsum dolor sit amet, consectetur adipiscing elit. ".repeat(20);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < TASKS; i++) {
            String status = STATUSES[i % 3];
            Timestamp created = Timestamp.from(base.plusSeconds(i));
            rows.add(new Object[] {ownerId, "Task number " + i + (i == 4242 ? " needle" : ""), description,
                    PRIORITIES[(i / 3) % 3], status, created, created,
                    "COMPLETED".equals(status) ? created : null, "perf-" + i});
            if (i % 10 == 0) {
                rows.add(new Object[] {otherId, "Other " + i, null, "LOW", "TODO", created, created, null, "o-" + i});
            }
        }
        jdbcTemplate.batchUpdate("INSERT INTO task (owner_id, title, description, priority, status, created_at, "
                + "updated_at, completed_at, version, idempotency_key) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?)", rows);
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM task");
        jdbcTemplate.update("DELETE FROM user_account");
    }

    @Test
    @DisplayName("NFR-04 list, filter, search hit and search miss each respond within 2 seconds")
    void responseTimes() throws Exception {
        List<MockHttpServletRequestBuilder> requests = List.of(
                get("/api/v1/tasks"),
                get("/api/v1/tasks").param("status", "TODO").param("priority", "HIGH"),
                get("/api/v1/tasks").param("q", "needle"),
                get("/api/v1/tasks").param("q", "zzzz-not-present"));
        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request.with(user)).andExpect(status().isOk()); // warm-up
            long worst = 0;
            for (int run = 0; run < 5; run++) {
                long started = System.nanoTime();
                mockMvc.perform(request.with(user)).andExpect(status().isOk());
                worst = Math.max(worst, (System.nanoTime() - started) / 1_000_000);
            }
            assertThat(worst).as("worst response time in ms").isLessThan(LIMIT_MILLIS);
        }
    }
}
