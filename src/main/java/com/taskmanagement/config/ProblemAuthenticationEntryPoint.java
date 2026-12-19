package com.taskmanagement.config;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.taskmanagement.common.error.ErrorCode;
import com.taskmanagement.common.error.ProblemDetailFactory;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Writes a 401 {@code UNAUTHENTICATED} problem with {@code WWW-Authenticate: Basic}. Never includes task data. */
@Component
public class ProblemAuthenticationEntryPoint implements AuthenticationEntryPoint {

    static final String REALM = "task-management";
    private static final Logger log = LoggerFactory.getLogger(ProblemAuthenticationEntryPoint.class);

    private final ProblemDetailFactory problems;
    private final ObjectMapper objectMapper;

    public ProblemAuthenticationEntryPoint(ProblemDetailFactory problems, ObjectMapper objectMapper) {
        this.problems = problems;
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        log.info("Authentication failed for {} {} from {}", request.getMethod(), request.getRequestURI(),
                request.getRemoteAddr());
        ProblemDetail problem = problems.create(ErrorCode.UNAUTHENTICATED, request.getRequestURI());
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"" + REALM + "\"");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
