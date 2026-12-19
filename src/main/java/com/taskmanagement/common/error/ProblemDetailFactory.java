package com.taskmanagement.common.error;

import java.net.URI;
import java.util.List;

import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/** Builds RFC 7807 problem bodies consistently for the exception handler and the security entry point. */
@Component
public class ProblemDetailFactory {

    public static final String CODE = "code";
    public static final String ERRORS = "errors";

    public ProblemDetail create(ErrorCode code, String instance) {
        return create(code, code.defaultDetail(), instance);
    }

    public ProblemDetail create(ErrorCode code, String detail, String instance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setType(code.type());
        problem.setTitle(code.title());
        if (instance != null) {
            problem.setInstance(URI.create(instance));
        }
        problem.setProperty(CODE, code.name());
        return problem;
    }

    public ProblemDetail validation(List<FieldErrorResponse> errors, String instance) {
        ProblemDetail problem = create(ErrorCode.VALIDATION_FAILED, instance);
        problem.setProperty(ERRORS, List.copyOf(errors));
        return problem;
    }
}
