package com.taskmanagement.common.error;

/** One entry of the {@code errors} member of a VALIDATION_FAILED problem. */
public record FieldErrorResponse(String field, String message) {
}
