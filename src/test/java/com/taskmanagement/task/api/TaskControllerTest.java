package com.taskmanagement.task.api;

import static com.taskmanagement.support.TaskTestDataBuilder.aTask;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.taskmanagement.common.error.ProblemDetailFactory;
import com.taskmanagement.common.error.TaskNotFoundException;
import com.taskmanagement.common.error.TaskVersionConflictException;
import com.taskmanagement.config.ProblemAuthenticationEntryPoint;
import com.taskmanagement.config.SecurityConfig;
import com.taskmanagement.task.api.dto.CreateTaskRequest;
import com.taskmanagement.task.api.dto.TaskSearchCriteria;
import com.taskmanagement.task.api.dto.UpdateTaskRequest;
import com.taskmanagement.task.domain.Task;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;
import com.taskmanagement.task.service.CreateResult;
import com.taskmanagement.task.service.TaskService;
import com.taskmanagement.user.api.UserController;
import com.taskmanagement.user.security.AuthenticatedUser;

@WebMvcTest(controllers = {TaskController.class, UserController.class})
@Import({SecurityConfig.class, ProblemAuthenticationEntryPoint.class, ProblemDetailFactory.class, TaskMapper.class})
class TaskControllerTest {

    private static final RequestPostProcessor ALICE = user(new AuthenticatedUser(1L, "alice", "unused"));
    private static final String KEY = "7f1c2a9e-3b5d-4c61-9f0e-2d8a1b4c6e10";
    private static final Instant CREATED = Instant.parse("2026-12-18T09:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TaskService taskService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    private static Task storedTask(long id, long version) {
        return aTask().withTitle("Prepare quarterly report").withDescription("Include the invoice summary.")
                .withPriority(TaskPriority.HIGH).createdAt(CREATED).persisted(id, version).build();
    }

    private static MockHttpServletRequestBuilder createRequest(String json) {
        return post("/api/v1/tasks").with(ALICE).header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private static MockHttpServletRequestBuilder updateRequest(String json) {
        return put("/api/v1/tasks/42").with(ALICE).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    @Nested
    @DisplayName("POST /api/v1/tasks")
    class Create {

        @Test
        @DisplayName("AC-01.1 new task -> 201 with Location and ISO-8601 UTC millisecond timestamps")
        void created() throws Exception {
            when(taskService.create(any(), eq(KEY))).thenReturn(CreateResult.created(storedTask(42L, 0L)));

            mockMvc.perform(createRequest("""
                            {"title":"  Prepare quarterly report ","description":"Include the invoice summary.",
                             "priority":"HIGH","status":"TODO"}"""))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Location", "/api/v1/tasks/42"))
                    .andExpect(header().doesNotExist("Idempotent-Replayed"))
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.id").value(42))
                    .andExpect(jsonPath("$.priority").value("HIGH"))
                    .andExpect(jsonPath("$.status").value("TODO"))
                    .andExpect(jsonPath("$.createdAt").value("2026-12-18T09:00:00.000Z"))
                    .andExpect(jsonPath("$.updatedAt").value("2026-12-18T09:00:00.000Z"))
                    .andExpect(jsonPath("$.completedAt").isEmpty())
                    .andExpect(jsonPath("$.version").value(0));
        }

        @Test
        @DisplayName("AC-01.9 replay -> 200 with Idempotent-Replayed: true and the original task")
        void replayed() throws Exception {
            when(taskService.create(any(), eq(KEY))).thenReturn(CreateResult.replayed(storedTask(42L, 3L)));

            mockMvc.perform(createRequest("{\"title\":\"Anything\"}"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Idempotent-Replayed", "true"))
                    .andExpect(header().string("Location", "/api/v1/tasks/42"))
                    .andExpect(jsonPath("$.id").value(42))
                    .andExpect(jsonPath("$.version").value(3));
        }

        @Test
        @DisplayName("BR-12 read-only fields in the body are ignored; the request reaches the service")
        void readOnlyFieldsIgnored() throws Exception {
            when(taskService.create(any(), eq(KEY))).thenReturn(CreateResult.created(storedTask(42L, 0L)));
            ArgumentCaptor<CreateTaskRequest> captor = ArgumentCaptor.forClass(CreateTaskRequest.class);

            mockMvc.perform(createRequest("""
                            {"title":"T","id":999,"createdAt":"2000-01-01T00:00:00Z","completedAt":null}"""))
                    .andExpect(status().isCreated());

            verify(taskService).create(captor.capture(), eq(KEY));
            assertThat(captor.getValue()).isEqualTo(new CreateTaskRequest("T", null, null, null));
        }

        @Test
        @DisplayName("AC-01.4 blank title -> 400 'Title is required.'")
        void blankTitle() throws Exception {
            mockMvc.perform(createRequest("{\"title\":\"   \"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.type").value("https://taskmanagement.example/problems/validation-failed"))
                    .andExpect(jsonPath("$.instance").value("/api/v1/tasks"))
                    .andExpect(jsonPath("$.detail").value("One or more fields are invalid. Correct them and try again."))
                    .andExpect(jsonPath("$.errors", hasSize(1)))
                    .andExpect(jsonPath("$.errors[0].field").value("title"))
                    .andExpect(jsonPath("$.errors[0].message").value("Title is required."));
            verify(taskService, never()).create(any(), anyString());
        }

        @Test
        @DisplayName("AC-01.4 / M-1 title of only Unicode spaces (U+2003, U+3000) -> 400 'Title is required.'")
        void unicodeWhitespaceTitle() throws Exception {
            mockMvc.perform(createRequest("{\"title\":\"\\u2003\\u3000\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors", hasSize(1)))
                    .andExpect(jsonPath("$.errors[0].field").value("title"))
                    .andExpect(jsonPath("$.errors[0].message").value("Title is required."));
            verify(taskService, never()).create(any(), anyString());
        }

        @Test
        @DisplayName("AC-01.4 missing title -> 400 'Title is required.'")
        void missingTitle() throws Exception {
            mockMvc.perform(createRequest("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("title"))
                    .andExpect(jsonPath("$.errors[0].message").value("Title is required."));
        }

        @Test
        @DisplayName("AC-01.5 201-character title and 5,001-character description -> 400 with maximum lengths")
        void tooLong() throws Exception {
            String json = "{\"title\":\"" + "a".repeat(201) + "\",\"description\":\"" + "b".repeat(5001) + "\"}";

            mockMvc.perform(createRequest(json))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors", hasSize(2)))
                    .andExpect(jsonPath("$.errors[?(@.field=='title')].message")
                            .value("Title must be 200 characters or fewer."))
                    .andExpect(jsonPath("$.errors[?(@.field=='description')].message")
                            .value("Description must be 5000 characters or fewer."));
        }

        @Test
        @DisplayName("EC-02 exactly 200 characters (after trimming) is accepted")
        void atLimit() throws Exception {
            when(taskService.create(any(), eq(KEY))).thenReturn(CreateResult.created(storedTask(42L, 0L)));

            mockMvc.perform(createRequest("{\"title\":\"  " + "a".repeat(200) + "  \"}"))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("AC-01.6 invalid priority -> 400 listing LOW, MEDIUM, HIGH")
        void invalidPriority() throws Exception {
            mockMvc.perform(createRequest("{\"title\":\"T\",\"priority\":\"URGENT\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("priority"))
                    .andExpect(jsonPath("$.errors[0].message").value("Priority must be one of: LOW, MEDIUM, HIGH."));
        }

        @Test
        @DisplayName("AC-01.6 invalid status (including lower case) -> 400 listing TODO, IN_PROGRESS, COMPLETED")
        void invalidStatus() throws Exception {
            for (String value : List.of("DONE", "todo")) {
                mockMvc.perform(createRequest("{\"title\":\"T\",\"status\":\"" + value + "\"}"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.errors[0].field").value("status"))
                        .andExpect(jsonPath("$.errors[0].message")
                                .value("Status must be one of: TODO, IN_PROGRESS, COMPLETED."));
            }
        }

        @Test
        @DisplayName("BR-21 missing Idempotency-Key -> 400 with field Idempotency-Key")
        void missingIdempotencyKey() throws Exception {
            mockMvc.perform(post("/api/v1/tasks").with(ALICE).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"T\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"))
                    .andExpect(jsonPath("$.errors[0].message").value("Idempotency-Key header is required."));
        }

        @Test
        @DisplayName("BR-21 badly formatted Idempotency-Key -> 400")
        void invalidIdempotencyKey() throws Exception {
            mockMvc.perform(post("/api/v1/tasks").with(ALICE).header("Idempotency-Key", "not valid!")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"T\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"));
        }

        @Test
        @DisplayName("Malformed JSON -> 400 MALFORMED_REQUEST")
        void malformedJson() throws Exception {
            mockMvc.perform(createRequest("{\"title\": "))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        }

        @Test
        @DisplayName("Non-JSON body -> 415 UNSUPPORTED_MEDIA_TYPE")
        void unsupportedMediaType() throws Exception {
            mockMvc.perform(post("/api/v1/tasks").with(ALICE).header("Idempotency-Key", KEY)
                            .contentType(MediaType.TEXT_PLAIN).content("title"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/tasks")
    class Search {

        @Test
        @DisplayName("AC-08.4 repeated and comma-separated filters are bound; criteria echoed; defaults applied")
        void bindsFilters() throws Exception {
            when(taskService.search(any())).thenReturn(new PageImpl<>(List.of(storedTask(42L, 3L)), PageRequest.of(0, 20), 1));
            ArgumentCaptor<TaskSearchCriteria> captor = ArgumentCaptor.forClass(TaskSearchCriteria.class);

            mockMvc.perform(get("/api/v1/tasks").with(ALICE)
                            .param("q", "  report ")
                            .param("status", "IN_PROGRESS", "TODO")
                            .param("priority", "HIGH,LOW")
                            .param("sort", "title,asc"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.content[0].id").value(42))
                    .andExpect(jsonPath("$.page.number").value(0))
                    .andExpect(jsonPath("$.page.size").value(20))
                    .andExpect(jsonPath("$.page.totalElements").value(1))
                    .andExpect(jsonPath("$.page.totalPages").value(1))
                    .andExpect(jsonPath("$.criteria.q").value("report"))
                    .andExpect(jsonPath("$.criteria.status[0]").value("TODO"))
                    .andExpect(jsonPath("$.criteria.status[1]").value("IN_PROGRESS"))
                    .andExpect(jsonPath("$.criteria.priority[0]").value("LOW"))
                    .andExpect(jsonPath("$.criteria.priority[1]").value("HIGH"));

            verify(taskService).search(captor.capture());
            TaskSearchCriteria criteria = captor.getValue();
            assertThat(criteria.status()).containsExactlyInAnyOrder(TaskStatus.TODO, TaskStatus.IN_PROGRESS);
            assertThat(criteria.priority()).containsExactlyInAnyOrder(TaskPriority.HIGH, TaskPriority.LOW);
            assertThat(criteria.page()).isZero();
            assertThat(criteria.size()).isEqualTo(20);
        }

        @Test
        @DisplayName("AC-06.2 / AC-07.4 no match -> 200 with empty content")
        void emptyResult() throws Exception {
            when(taskService.search(any())).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

            mockMvc.perform(get("/api/v1/tasks").with(ALICE).param("q", "zzzz"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(0)))
                    .andExpect(jsonPath("$.page.totalElements").value(0));
        }

        @Test
        @DisplayName("AC-07.10 search text over 200 characters -> 400")
        void searchTooLong() throws Exception {
            mockMvc.perform(get("/api/v1/tasks").with(ALICE).param("q", "x".repeat(201)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("q"))
                    .andExpect(jsonPath("$.errors[0].message").value("Search text must be 200 characters or fewer."));
            verify(taskService, never()).search(any());
        }

        @Test
        @DisplayName("Invalid status filter value -> 400 listing allowed values")
        void invalidStatusFilter() throws Exception {
            mockMvc.perform(get("/api/v1/tasks").with(ALICE).param("status", "DONE"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("status"))
                    .andExpect(jsonPath("$.errors[0].message").value("Status must be one of: TODO, IN_PROGRESS, COMPLETED."));
        }

        @Test
        @DisplayName("Page size 0 or 101, and negative page -> 400")
        void invalidPaging() throws Exception {
            for (String size : List.of("0", "101")) {
                mockMvc.perform(get("/api/v1/tasks").with(ALICE).param("size", size))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.errors[0].field").value("size"))
                        .andExpect(jsonPath("$.errors[0].message").value("Page size must be between 1 and 100."));
            }
            mockMvc.perform(get("/api/v1/tasks").with(ALICE).param("page", "-1"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("page"));
            mockMvc.perform(get("/api/v1/tasks").with(ALICE).param("page", "abc"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("page"))
                    .andExpect(jsonPath("$.errors[0].message").value("Page must be a whole number."));
        }
    }

    @Nested
    @DisplayName("GET/PUT/DELETE /api/v1/tasks/{id}")
    class SingleTask {

        @Test
        @DisplayName("AC-06.4 get returns all attributes")
        void getTask() throws Exception {
            when(taskService.get(42L)).thenReturn(storedTask(42L, 3L));

            mockMvc.perform(get("/api/v1/tasks/42").with(ALICE))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.title").value("Prepare quarterly report"))
                    .andExpect(jsonPath("$.description").value("Include the invoice summary."))
                    .andExpect(jsonPath("$.priority").value("HIGH"))
                    .andExpect(jsonPath("$.status").value("TODO"))
                    .andExpect(jsonPath("$.createdAt").value("2026-12-18T09:00:00.000Z"))
                    .andExpect(jsonPath("$.updatedAt").exists())
                    .andExpect(jsonPath("$.version").value(3));
        }

        @Test
        @DisplayName("AC-10.2 not found -> 404 TASK_NOT_FOUND with the uniform message")
        void notFound() throws Exception {
            when(taskService.get(42L)).thenThrow(new TaskNotFoundException(42L, 1L));

            mockMvc.perform(get("/api/v1/tasks/42").with(ALICE))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"))
                    .andExpect(jsonPath("$.detail").value("This task no longer exists or is not available."))
                    .andExpect(content().string(not(containsString("user 1"))));
        }

        @Test
        @DisplayName("Non-numeric id -> 400 MALFORMED_REQUEST")
        void nonNumericId() throws Exception {
            mockMvc.perform(get("/api/v1/tasks/abc").with(ALICE))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        }

        @Test
        @DisplayName("AC-02.1 update -> 200 with the new values")
        void update() throws Exception {
            Task updated = storedTask(42L, 4L);
            when(taskService.update(eq(42L), any())).thenReturn(updated);
            ArgumentCaptor<UpdateTaskRequest> captor = ArgumentCaptor.forClass(UpdateTaskRequest.class);

            mockMvc.perform(updateRequest("""
                            {"title":"Prepare quarterly report","description":null,"priority":"HIGH",
                             "status":"COMPLETED","version":3}"""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.version").value(4));

            verify(taskService).update(eq(42L), captor.capture());
            assertThat(captor.getValue()).isEqualTo(new UpdateTaskRequest("Prepare quarterly report", null,
                    TaskPriority.HIGH, TaskStatus.COMPLETED, 3L));
        }

        @Test
        @DisplayName("AC-02.2 / AC-04.3 update missing title, priority, status and version -> 400 for each")
        void updateMissingFields() throws Exception {
            mockMvc.perform(updateRequest("{\"title\":\"\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors", hasSize(4)))
                    .andExpect(jsonPath("$.errors[?(@.field=='title')].message").value("Title is required."))
                    .andExpect(jsonPath("$.errors[?(@.field=='priority')]").exists())
                    .andExpect(jsonPath("$.errors[?(@.field=='status')]").exists())
                    .andExpect(jsonPath("$.errors[?(@.field=='version')].message")
                            .value("Version is required. Reload the task and try again."));
            verify(taskService, never()).update(any(), any());
        }

        @Test
        @DisplayName("AC-02.2 / M-1 update with a title of only Unicode spaces -> 400 'Title is required.'")
        void updateUnicodeWhitespaceTitle() throws Exception {
            mockMvc.perform(updateRequest("""
                            {"title":"\\u2003\\u3000","priority":"HIGH","status":"TODO","version":3}"""))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors", hasSize(1)))
                    .andExpect(jsonPath("$.errors[0].field").value("title"))
                    .andExpect(jsonPath("$.errors[0].message").value("Title is required."));
            verify(taskService, never()).update(any(), any());
        }

        @Test
        @DisplayName("AC-02.5 stale version -> 409 TASK_VERSION_CONFLICT with currentTask")
        void conflict() throws Exception {
            when(taskService.update(eq(42L), any()))
                    .thenThrow(new TaskVersionConflictException(storedTask(42L, 4L), 3L));

            mockMvc.perform(updateRequest("""
                            {"title":"T","priority":"HIGH","status":"TODO","version":3}"""))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("TASK_VERSION_CONFLICT"))
                    .andExpect(jsonPath("$.title").value("Task was changed elsewhere"))
                    .andExpect(jsonPath("$.currentTask.id").value(42))
                    .andExpect(jsonPath("$.currentTask.version").value(4))
                    .andExpect(jsonPath("$.currentTask.createdAt").value("2026-12-18T09:00:00.000Z"));
        }

        @Test
        @DisplayName("AC-03.2 delete -> 204")
        void deleteTask() throws Exception {
            mockMvc.perform(delete("/api/v1/tasks/42").with(ALICE))
                    .andExpect(status().isNoContent());
            verify(taskService).delete(42L);
        }

        @Test
        @DisplayName("AC-03.4 delete of an already deleted task -> 404")
        void deleteNotFound() throws Exception {
            doThrow(new TaskNotFoundException(42L, 1L)).when(taskService).delete(42L);

            mockMvc.perform(delete("/api/v1/tasks/42").with(ALICE))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
        }

        @Test
        @DisplayName("Unsupported method -> 405 METHOD_NOT_ALLOWED")
        void methodNotAllowed() throws Exception {
            mockMvc.perform(patch("/api/v1/tasks/42").with(ALICE))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        }

        @Test
        @DisplayName("Unexpected exception -> 500 INTERNAL_ERROR with correlation id and no internals")
        void unexpected() throws Exception {
            when(taskService.get(42L)).thenThrow(new IllegalStateException("SELECT secret FROM task"));

            mockMvc.perform(get("/api/v1/tasks/42").with(ALICE))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                    .andExpect(jsonPath("$.correlationId").isNotEmpty())
                    .andExpect(content().string(not(containsString("SELECT"))))
                    .andExpect(content().string(not(containsString("IllegalStateException"))));
        }
    }

    @Nested
    @DisplayName("Security")
    class Security {

        @Test
        @DisplayName("AC-10.3 no credentials -> 401 UNAUTHENTICATED with WWW-Authenticate and no task data")
        void unauthenticated() throws Exception {
            mockMvc.perform(get("/api/v1/tasks/42"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("WWW-Authenticate", "Basic realm=\"task-management\""))
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                    .andExpect(jsonPath("$.title").exists())
                    .andExpect(jsonPath("$.id").doesNotExist());
            verify(taskService, never()).get(any());
        }

        @Test
        @DisplayName("FR-22 GET /api/v1/users/me returns the signed-in username")
        void currentUser() throws Exception {
            mockMvc.perform(get("/api/v1/users/me").with(ALICE))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value("alice"));
        }
    }
}
