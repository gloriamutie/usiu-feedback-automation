package com.usiu.feedback.survey.exception;

import java.util.stream.Collectors;
import java.net.URI;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler({SurveyAccessNotFoundException.class, SurveyUnavailableException.class,
            SurveyResponseCompletedException.class})
    public ResponseEntity<ProblemDetail> surveyAccess(RuntimeException exception) {
        var status = exception instanceof SurveyAccessNotFoundException ? HttpStatus.NOT_FOUND
                : exception instanceof SurveyUnavailableException ? HttpStatus.GONE : HttpStatus.CONFLICT;
        var problem = ProblemDetail.forStatusAndDetail(status, exception.getMessage());
        // Do not echo the bearer token in ProblemDetail's default request-URI instance.
        problem.setInstance(URI.create("/internal/v1/survey-access"));
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(problem);
    }

    @ExceptionHandler(InvitationConfigurationException.class)
    public ProblemDetail invitationConfiguration(InvitationConfigurationException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @ExceptionHandler(SurveyNotFoundException.class)
    public ProblemDetail notFound(SurveyNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(InvalidSurveyException.class)
    public ProblemDetail invalid(InvalidSurveyException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(SurveyConflictException.class)
    public ProblemDetail conflict(SurveyConflictException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail concurrentUpdate(OptimisticLockingFailureException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Survey changed concurrently; retrieve the current survey and retry");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail validation(MethodArgumentNotValidException exception) {
        var detail = exception.getBindingResult().getFieldErrors().stream()
                .map(e -> e.getField() + ": " + e.getDefaultMessage()).sorted().collect(Collectors.joining("; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ProblemDetail missingFile(MissingServletRequestPartException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Multipart field file is required");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail oversizedFile(MaxUploadSizeExceededException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "CSV upload exceeds the configured size limit");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail malformed(HttpMessageNotReadableException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Invalid JSON body, enum value, or date format");
    }
}
