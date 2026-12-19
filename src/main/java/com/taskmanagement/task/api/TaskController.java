package com.taskmanagement.task.api;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.taskmanagement.task.api.dto.CreateTaskRequest;
import com.taskmanagement.task.api.dto.TaskPageResponse;
import com.taskmanagement.task.api.dto.TaskResponse;
import com.taskmanagement.task.api.dto.TaskSearchCriteria;
import com.taskmanagement.task.api.dto.UpdateTaskRequest;
import com.taskmanagement.task.service.CreateResult;
import com.taskmanagement.task.service.TaskService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

/** HTTP mapping for the task resource. No business logic and no exception handling here. */
@RestController
@RequestMapping(TaskController.BASE_PATH)
public class TaskController {

    static final String BASE_PATH = "/api/v1/tasks";
    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final TaskService taskService;
    private final TaskMapper taskMapper;

    public TaskController(TaskService taskService, TaskMapper taskMapper) {
        this.taskService = taskService;
        this.taskMapper = taskMapper;
    }

    @PostMapping
    public ResponseEntity<TaskResponse> create(
            @RequestHeader(IDEMPOTENCY_KEY)
            @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "{task.idempotencyKey.format}") String idempotencyKey,
            @Valid @RequestBody CreateTaskRequest request) {
        CreateResult result = taskService.create(request, idempotencyKey);
        TaskResponse body = taskMapper.toResponse(result.task());
        URI location = URI.create(BASE_PATH + "/" + body.id());
        if (result.replayed()) {
            return ResponseEntity.ok().location(location).header(IDEMPOTENT_REPLAYED, "true").body(body);
        }
        return ResponseEntity.created(location).body(body);
    }

    @GetMapping
    public TaskPageResponse search(@Valid @ModelAttribute TaskSearchCriteria criteria) {
        return taskMapper.toPageResponse(taskService.search(criteria), criteria);
    }

    @GetMapping("/{id}")
    public TaskResponse get(@PathVariable Long id) {
        return taskMapper.toResponse(taskService.get(id));
    }

    @PutMapping("/{id}")
    public TaskResponse update(@PathVariable Long id, @Valid @RequestBody UpdateTaskRequest request) {
        return taskMapper.toResponse(taskService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        taskService.delete(id);
    }
}
