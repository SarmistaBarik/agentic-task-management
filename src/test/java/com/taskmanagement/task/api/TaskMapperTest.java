package com.taskmanagement.task.api;

import static com.taskmanagement.support.TaskTestDataBuilder.aTask;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.taskmanagement.task.api.dto.TaskPageResponse;
import com.taskmanagement.task.api.dto.TaskResponse;
import com.taskmanagement.task.api.dto.TaskSearchCriteria;
import com.taskmanagement.task.domain.Task;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

class TaskMapperTest {

    private final TaskMapper mapper = new TaskMapper();

    @Test
    @DisplayName("FR-21 all fields mapped, including null description/completedAt and version")
    void mapsAllFields() {
        Task task = aTask().withTitle("T").withPriority(TaskPriority.HIGH).withStatus(TaskStatus.IN_PROGRESS)
                .persisted(9L, 3L).build();

        TaskResponse response = mapper.toResponse(task);

        assertThat(response).isEqualTo(new TaskResponse(9L, "T", null, TaskPriority.HIGH, TaskStatus.IN_PROGRESS,
                task.getCreatedAt(), task.getUpdatedAt(), null, 3L));
    }

    @Test
    @DisplayName("Page response carries metadata and the normalised criteria in enum order")
    void mapsPage() {
        Task task = aTask().persisted(1L, 0L).build();
        TaskSearchCriteria criteria = new TaskSearchCriteria("  report ",
                Set.of(TaskStatus.IN_PROGRESS, TaskStatus.TODO), Set.of(TaskPriority.HIGH), 0, 20);

        TaskPageResponse page = mapper.toPageResponse(new PageImpl<>(List.of(task), PageRequest.of(0, 20), 1), criteria);

        assertThat(page.content()).hasSize(1);
        assertThat(page.page()).isEqualTo(new TaskPageResponse.PageMetadata(0, 20, 1, 1));
        assertThat(page.criteria().q()).isEqualTo("report");
        assertThat(page.criteria().status()).containsExactly(TaskStatus.TODO, TaskStatus.IN_PROGRESS);
        assertThat(page.criteria().priority()).containsExactly(TaskPriority.HIGH);
    }
}
