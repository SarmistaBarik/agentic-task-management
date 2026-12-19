package com.taskmanagement.common.error;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.taskmanagement.task.api.TaskMapper;
import com.taskmanagement.task.domain.TaskPriority;
import com.taskmanagement.task.domain.TaskStatus;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

/**
 * Translates every exception into an RFC 7807 {@code application/problem+json} response with a stable {@code code}
 * and a plain-language {@code detail}. Never exposes stack traces, SQL or task text; logs ids only (A-17).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String TYPE_MISMATCH = "typeMismatch";

    private final ProblemDetailFactory problems;
    private final TaskMapper taskMapper;

    public GlobalExceptionHandler(ProblemDetailFactory problems, TaskMapper taskMapper) {
        this.problems = problems;
        this.taskMapper = taskMapper;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleInvalidBody(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<FieldErrorResponse> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::toFieldError)
                .toList();
        return respond(problems.validation(errors, request.getRequestURI()));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleInvalidParameters(HandlerMethodValidationException ex,
                                                                 HttpServletRequest request) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> {
            if (result instanceof ParameterErrors parameterErrors) {
                // @Valid request body or model attribute validated as part of method validation.
                parameterErrors.getFieldErrors().forEach(error -> errors.add(toFieldError(error)));
            } else {
                String field = parameterName(result.getMethodParameter());
                result.getResolvableErrors().forEach(error ->
                        errors.add(new FieldErrorResponse(field, error.getDefaultMessage())));
            }
        });
        return respond(problems.validation(errors, request.getRequestURI()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException ex,
                                                                   HttpServletRequest request) {
        List<FieldErrorResponse> errors = ex.getConstraintViolations().stream()
                .map(violation -> new FieldErrorResponse(lastNode(violation.getPropertyPath().toString()),
                        violation.getMessage()))
                .toList();
        return respond(problems.validation(errors, request.getRequestURI()));
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ProblemDetail> handleMissingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
        FieldErrorResponse error = new FieldErrorResponse(ex.getHeaderName(), ex.getHeaderName() + " header is required.");
        return respond(problems.validation(List.of(error), request.getRequestURI()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        if (ex.getCause() instanceof InvalidFormatException invalid && invalid.getTargetType() != null
                && invalid.getTargetType().isEnum()) {
            String field = jsonPath(invalid);
            FieldErrorResponse error = new FieldErrorResponse(field, allowedValuesMessage(field, invalid.getTargetType()));
            return respond(problems.validation(List.of(error), request.getRequestURI()));
        }
        return respond(problems.create(ErrorCode.MALFORMED_REQUEST, request.getRequestURI()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                            HttpServletRequest request) {
        return respond(problems.create(ErrorCode.MALFORMED_REQUEST, request.getRequestURI()));
    }

    @ExceptionHandler(TaskNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleTaskNotFound(TaskNotFoundException ex, HttpServletRequest request) {
        log.info("Task access refused: {}", ex.getMessage());
        return respond(problems.create(ErrorCode.TASK_NOT_FOUND, request.getRequestURI()));
    }

    @ExceptionHandler(TaskVersionConflictException.class)
    public ResponseEntity<ProblemDetail> handleVersionConflict(TaskVersionConflictException ex, HttpServletRequest request) {
        log.info("Task update rejected: {}", ex.getMessage());
        ProblemDetail problem = problems.create(ErrorCode.TASK_VERSION_CONFLICT, request.getRequestURI());
        problem.setProperty("currentTask", taskMapper.toResponse(ex.getCurrentTask()));
        return respond(problem);
    }

    /** A concurrent change the service could not resolve (e.g. a task deleted while being deleted elsewhere). */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimisticLock(OptimisticLockingFailureException ex,
                                                              HttpServletRequest request) {
        log.info("Unresolved concurrent modification on {}", request.getRequestURI());
        return respond(problems.create(ErrorCode.TASK_VERSION_CONFLICT, request.getRequestURI()));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex,
                                                                HttpServletRequest request) {
        return ResponseEntity.status(ErrorCode.METHOD_NOT_ALLOWED.status())
                .headers(ex.getHeaders())
                .body(problems.create(ErrorCode.METHOD_NOT_ALLOWED, request.getRequestURI()));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex,
                                                                    HttpServletRequest request) {
        return ResponseEntity.status(ErrorCode.UNSUPPORTED_MEDIA_TYPE.status())
                .headers(ex.getHeaders())
                .body(problems.create(ErrorCode.UNSUPPORTED_MEDIA_TYPE, request.getRequestURI()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        return respond(problems.create(ErrorCode.RESOURCE_NOT_FOUND, request.getRequestURI()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            // Other framework-level client errors (e.g. 406): keep their status, never report them as 500.
            HttpStatusCode status = errorResponse.getStatusCode();
            ProblemDetail problem = problems.create(ErrorCode.MALFORMED_REQUEST, request.getRequestURI());
            problem.setStatus(status.value());
            return ResponseEntity.status(status).body(problem);
        }
        String correlationId = UUID.randomUUID().toString();
        log.error("Unexpected error [correlationId={}] on {} {}", correlationId, request.getMethod(),
                request.getRequestURI(), ex);
        ProblemDetail problem = problems.create(ErrorCode.INTERNAL_ERROR, request.getRequestURI());
        problem.setProperty("correlationId", correlationId);
        return respond(problem);
    }

    private ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }

    private FieldErrorResponse toFieldError(FieldError error) {
        if (error.isBindingFailure() || TYPE_MISMATCH.equals(error.getCode())) {
            return new FieldErrorResponse(error.getField(), typeMismatchMessage(error.getField()));
        }
        return new FieldErrorResponse(error.getField(), error.getDefaultMessage());
    }

    private static String typeMismatchMessage(String field) {
        return switch (field) {
            case "status" -> allowedValuesMessage(field, TaskStatus.class);
            case "priority" -> allowedValuesMessage(field, TaskPriority.class);
            default -> capitalize(field) + " must be a whole number.";
        };
    }

    private static String allowedValuesMessage(String field, Class<?> enumType) {
        String allowed = Arrays.stream(enumType.getEnumConstants())
                .map(Object::toString)
                .collect(Collectors.joining(", "));
        return capitalize(field) + " must be one of: " + allowed + ".";
    }

    private static String jsonPath(JsonMappingException ex) {
        return ex.getPath().stream()
                .map(reference -> reference.getFieldName() != null
                        ? reference.getFieldName() : String.valueOf(reference.getIndex()))
                .collect(Collectors.joining("."));
    }

    private static String parameterName(MethodParameter parameter) {
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        if (header != null) {
            String headerName = header.value().isEmpty() ? header.name() : header.value();
            if (!headerName.isEmpty()) {
                return headerName;
            }
        }
        String name = parameter.getParameterName();
        return name != null ? name : "parameter";
    }

    private static String lastNode(String propertyPath) {
        int dot = propertyPath.lastIndexOf('.');
        return dot >= 0 ? propertyPath.substring(dot + 1) : propertyPath;
    }

    private static String capitalize(String text) {
        if (text == null || text.isEmpty()) {
            return "Value";
        }
        return text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }
}
