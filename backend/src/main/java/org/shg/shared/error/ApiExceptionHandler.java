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
    @ExceptionHandler(ApiException.class)
    ProblemDetail application(ApiException error) { return problem(error.status(), error.code(), error.getMessage()); }

    @ExceptionHandler(AuthenticationException.class)
    ProblemDetail authentication() { return problem(401, "AUTHENTICATION_FAILED", "Authentication failed."); }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail access() { return problem(403, "ACCESS_DENIED", "The operation is not permitted."); }

    @ExceptionHandler({BindException.class, HttpMessageNotReadableException.class,
            HandlerMethodValidationException.class, IllegalArgumentException.class})
    ProblemDetail validation() { return problem(400, "INVALID_REQUEST", "Check the request fields and values."); }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integrity() { return problem(409, "STATE_CONFLICT", "The operation conflicts with existing data."); }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception error) {
        var result = problem(500, "INTERNAL_ERROR", "The operation could not be completed.");
        org.slf4j.LoggerFactory.getLogger(ApiExceptionHandler.class).error("Request failed: type={}, correlationId={}",
                error.getClass().getSimpleName(), result.getProperties().get("correlationId"));
        return result;
    }

    private static ProblemDetail problem(int status, String code, String message) {
        var problem = ProblemDetail.forStatusAndDetail(org.springframework.http.HttpStatusCode.valueOf(status), message);
        problem.setProperty("code", code);
        problem.setProperty("correlationId", UUID.randomUUID().toString());
        return problem;
    }
}
