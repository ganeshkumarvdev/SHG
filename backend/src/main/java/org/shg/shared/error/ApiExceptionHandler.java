package org.shg.shared.error;

import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ApiExceptionHandler.class);
    @ExceptionHandler(ApiException.class)
    ProblemDetail application(ApiException error) { return problem(error.status(), error.code(), error.getMessage()); }

    @ExceptionHandler(AuthenticationException.class)
    ProblemDetail authentication() { return problem(401, "AUTHENTICATION_FAILED", "Authentication failed."); }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail access() { return problem(403, "ACCESS_DENIED", "The operation is not permitted."); }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    ProblemDetail method() { return problem(405, "METHOD_NOT_ALLOWED", "The HTTP method is not supported."); }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    ProblemDetail missing() { return problem(404, "NOT_FOUND", "The requested resource was not found."); }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    ProblemDetail uploadSize() { return problem(413,"EVIDENCE_SIZE","The upload exceeds the configured size limit."); }

    @ExceptionHandler({BindException.class, HttpMessageNotReadableException.class,
            HandlerMethodValidationException.class, IllegalArgumentException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class,
            org.springframework.web.multipart.MultipartException.class})
    ProblemDetail validation() { return problem(400, "INVALID_REQUEST", "Check the request fields and values."); }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integrity() { return problem(409, "STATE_CONFLICT", "The operation conflicts with existing data."); }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception error) {
        var result = problem(500, "INTERNAL_ERROR", "The operation could not be completed.");
        LOG.error("Request failed: type={}, correlationId={}",
                error.getClass().getSimpleName(), result.getProperties().get("correlationId"));
        return result;
    }

    private static ProblemDetail problem(int status, String code, String message) {
        var problem = ProblemDetail.forStatusAndDetail(org.springframework.http.HttpStatusCode.valueOf(status), message);
        problem.setProperty("code", code);
        problem.setProperty("correlationId", UUID.randomUUID().toString());
        if (status >= 400 && status < 500) {
            LOG.warn("Request rejected: status={}, code={}, correlationId={}",
                    status, code, problem.getProperties().get("correlationId"));
        }
        return problem;
    }
}
