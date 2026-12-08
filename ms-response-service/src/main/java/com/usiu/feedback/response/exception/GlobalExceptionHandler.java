package com.usiu.feedback.response.exception;

import java.net.URI;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ProblemDetail> api(ApiException exception) { return problem(exception.status(), exception.getMessage()); }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ProblemDetail> invalid(Exception exception) { return problem(400, "Invalid JSON or answer request"); }

    @ExceptionHandler({DataAccessException.class, org.springframework.transaction.TransactionException.class})
    public ResponseEntity<ProblemDetail> database(Exception exception) { return problem(503, "Response storage is unavailable"); }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> unexpected(Exception exception) {
        if (exception instanceof org.springframework.web.ErrorResponse error) {
            return problem(error.getStatusCode().value(), error.getBody().getTitle());
        }
        return problem(500, "Unexpected response service error");
    }

    private ResponseEntity<ProblemDetail> problem(int status, String message) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.valueOf(status), message);
        problem.setInstance(URI.create("/api/v1/public/surveys"));
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(problem);
    }
}
