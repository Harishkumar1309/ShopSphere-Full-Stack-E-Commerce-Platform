package com.cart.ecom_proj.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

public final class ProblemDetailsWriter {
    public static final String ERROR_TYPE_PREFIX = "urn:shopsphere:error:";

    private ProblemDetailsWriter() {
    }

    public static ProblemDetail build(
            HttpStatusCode statusCode,
            String title,
            String detail,
            String errorCode,
            HttpServletRequest request
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                statusCode,
                detail == null || detail.isBlank() ? defaultReason(statusCode) : detail
        );
        problem.setType(URI.create(ERROR_TYPE_PREFIX + errorCode));
        problem.setTitle(title == null || title.isBlank() ? defaultReason(statusCode) : title);
        if (request != null && request.getRequestURI() != null && !request.getRequestURI().isBlank()) {
            problem.setInstance(safeInstance(request.getRequestURI()));
        }
        return problem;
    }

    public static void write(
            ObjectMapper objectMapper,
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            String detail,
            String errorCode
    ) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        ProblemDetail problem = build(status, status.getReasonPhrase(), detail, errorCode, request);
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(), problem);
    }

    private static URI safeInstance(String uri) {
        try {
            return URI.create(uri);
        } catch (IllegalArgumentException ignored) {
            return URI.create("/");
        }
    }

    private static String defaultReason(HttpStatusCode statusCode) {
        HttpStatus resolved = HttpStatus.resolve(statusCode.value());
        return resolved != null ? resolved.getReasonPhrase() : "Error";
    }
}
