package com.cart.ecom_proj.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpServletRequest request
    ) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(fieldError.getField(), safeValidationMessage(fieldError.getDefaultMessage()));
        }
        // Log only field names, never rejected values or raw BindingResult contents.
        log.warn("Validation failed for {} {} on fields: {}",
                request.getMethod(), request.getRequestURI(), fieldErrors.keySet());

        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.BAD_REQUEST,
                "Validation failed",
                "One or more fields are invalid.",
                "validation-failed",
                request
        );
        if (!fieldErrors.isEmpty()) {
            problem.setProperty("fieldErrors", fieldErrors);
        }
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException exception,
            HttpServletRequest request
    ) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        exception.getConstraintViolations().forEach(violation -> {
            String path = violation.getPropertyPath() == null ? "field" : violation.getPropertyPath().toString();
            int lastDot = path.lastIndexOf('.');
            String field = lastDot >= 0 ? path.substring(lastDot + 1) : path;
            fieldErrors.putIfAbsent(field, safeValidationMessage(violation.getMessage()));
        });
        // Log only field names, never invalid values.
        log.warn("Constraint violation for {} {} on fields: {}",
                request.getMethod(), request.getRequestURI(), fieldErrors.keySet());

        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.BAD_REQUEST,
                "Validation failed",
                "One or more parameters are invalid.",
                "validation-failed",
                request
        );
        if (!fieldErrors.isEmpty()) {
            problem.setProperty("fieldErrors", fieldErrors);
        }
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ProblemDetail> handleRateLimitExceeded(
            RateLimitExceededException exception,
            HttpServletRequest request
    ) {
        log.warn("Rate limit exceeded for {} {}", request.getMethod(), request.getRequestURI());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.TOO_MANY_REQUESTS,
                "Too Many Requests",
                exception.getMessage(),
                "rate-limit-exceeded",
                request
        );
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(exception.getRetryAfterSeconds()))
                .body(problem);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatus(
            ResponseStatusException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        String title = status != null ? status.getReasonPhrase() : "Error";
        String detail = exception.getReason() != null && !exception.getReason().isBlank()
                ? exception.getReason()
                : title;
        String errorCode = status != null ? status.name().toLowerCase().replace('_', '-') : "request-error";
        log.warn("Request error {} {} -> {} {}",
                request.getMethod(), request.getRequestURI(), exception.getStatusCode().value(), errorCode);
        ProblemDetail problem = ProblemDetailsWriter.build(
                exception.getStatusCode(),
                title,
                detail,
                errorCode,
                request
        );
        return ResponseEntity.status(exception.getStatusCode()).body(problem);
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, PessimisticLockingFailureException.class})
    public ResponseEntity<ProblemDetail> handleLockingFailure(
            RuntimeException exception,
            HttpServletRequest request
    ) {
        log.warn("Concurrency conflict for {} {} ({})",
                request.getMethod(), request.getRequestURI(), exception.getClass().getSimpleName());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.CONFLICT,
                "Conflict",
                "The resource was updated by another request. Please try again.",
                "concurrency-conflict",
                request
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrityViolation(
            DataIntegrityViolationException exception,
            HttpServletRequest request
    ) {
        // Avoid logging raw SQL or parameter values that might contain PII or credentials.
        log.warn("Data integrity violation for {} {} ({})",
                request.getMethod(), request.getRequestURI(), exception.getClass().getSimpleName());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.CONFLICT,
                "Conflict",
                "The request conflicts with existing data.",
                "data-conflict",
                request
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleMessageNotReadable(
            HttpMessageNotReadableException exception,
            HttpServletRequest request
    ) {
        // Never include Jackson parse snippets that could echo sensitive request bodies.
        log.warn("Malformed request body for {} {}", request.getMethod(), request.getRequestURI());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                "Request body is missing or malformed.",
                "malformed-request",
                request
        );
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleMaxUploadSize(
            MaxUploadSizeExceededException exception,
            HttpServletRequest request
    ) {
        log.warn("Upload size exceeded for {} {}", request.getMethod(), request.getRequestURI());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "Payload Too Large",
                "Uploaded file exceeds the maximum allowed size.",
                "payload-too-large",
                request
        );
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(problem);
    }

    @ExceptionHandler({
            MissingServletRequestPartException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ProblemDetail> handleBadRequestParameters(
            Exception exception,
            HttpServletRequest request
    ) {
        String detail = "One or more required request parameters are missing or invalid.";
        if (exception instanceof MissingServletRequestPartException partEx) {
            detail = "Required part '" + partEx.getRequestPartName() + "' is missing.";
        } else if (exception instanceof MissingServletRequestParameterException paramEx) {
            detail = "Required parameter '" + paramEx.getParameterName() + "' is missing.";
        } else if (exception instanceof MethodArgumentTypeMismatchException mismatchEx) {
            detail = "Parameter '" + mismatchEx.getName() + "' has an invalid value.";
        }
        log.warn("Bad request parameter for {} {}: {}",
                request.getMethod(), request.getRequestURI(), detail);
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                detail,
                "invalid-parameter",
                request
        );
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception,
            HttpServletRequest request
    ) {
        log.warn("Method not allowed for {} {}", request.getMethod(), request.getRequestURI());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.METHOD_NOT_ALLOWED,
                "Method Not Allowed",
                "HTTP method '" + exception.getMethod() + "' is not supported for this endpoint.",
                "method-not-allowed",
                request
        );
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(problem);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> handleNoResourceFound(
            NoResourceFoundException exception,
            HttpServletRequest request
    ) {
        log.warn("Resource not found for {} {}", request.getMethod(), request.getRequestURI());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.NOT_FOUND,
                "Not Found",
                "The requested resource was not found.",
                "not-found",
                request
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(
            AccessDeniedException exception,
            HttpServletRequest request
    ) {
        log.warn("Access denied for {} {}", request.getMethod(), request.getRequestURI());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.FORBIDDEN,
                "Forbidden",
                "Access is forbidden.",
                "forbidden",
                request
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(problem);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(
            AuthenticationException exception,
            HttpServletRequest request
    ) {
        log.warn("Authentication failed for {} {}", request.getMethod(), request.getRequestURI());
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.UNAUTHORIZED,
                "Unauthorized",
                "Authentication is required.",
                "unauthorized",
                request
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(
            Exception exception,
            HttpServletRequest request
    ) {
        log.error("Unhandled exception for {} {}", request.getMethod(), request.getRequestURI(), exception);
        ProblemDetail problem = ProblemDetailsWriter.build(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal Server Error",
                "An unexpected error occurred.",
                "internal-error",
                request
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(problem);
    }

    private static String safeValidationMessage(String message) {
        return (message == null || message.isBlank()) ? "Invalid value." : message;
    }
}
