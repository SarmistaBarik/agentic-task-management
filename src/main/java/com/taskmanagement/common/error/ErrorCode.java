package com.taskmanagement.common.error;

import java.net.URI;

import org.springframework.http.HttpStatus;

/** Stable, machine-readable error codes returned in the {@code code} member of every problem response. */
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Validation failed",
            "One or more fields are invalid. Correct them and try again."),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "Malformed request",
            "The request could not be read. Check that it is well-formed and try again."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Sign-in required",
            "Sign in with a valid username and password to continue."),
    TASK_NOT_FOUND(HttpStatus.NOT_FOUND, "Task not found",
            "This task no longer exists or is not available."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found",
            "The requested address does not exist. Check the URL and try again."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed",
            "This action is not supported on this address."),
    TASK_VERSION_CONFLICT(HttpStatus.CONFLICT, "Task was changed elsewhere",
            "This task was changed after you opened it. Review the latest version and save again."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported media type",
            "Send the request body as JSON (Content-Type: application/json)."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error",
            "Something went wrong on our side. Try again later, and quote the correlation id if the problem continues.");

    private static final String TYPE_BASE = "https://taskmanagement.example/problems/";

    private final HttpStatus status;
    private final String title;
    private final String defaultDetail;

    ErrorCode(HttpStatus status, String title, String defaultDetail) {
        this.status = status;
        this.title = title;
        this.defaultDetail = defaultDetail;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }

    public String defaultDetail() {
        return defaultDetail;
    }

    public URI type() {
        return URI.create(TYPE_BASE + name().toLowerCase().replace('_', '-'));
    }
}
