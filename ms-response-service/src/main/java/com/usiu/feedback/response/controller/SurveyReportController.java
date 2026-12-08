package com.usiu.feedback.response.controller;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.usiu.feedback.response.dto.SurveyReport.*;
import com.usiu.feedback.response.service.SurveyReportService;
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/reports/surveys")
@Tag(name = "Survey reports", description = "Per-survey staff dashboard. Authentication is deferred; restrict deployment access.")
public class SurveyReportController {
    private final SurveyReportService service;
    @GetMapping("/{surveyId}/summary")
    @Operation(summary = "Dashboard metadata and participation counts", description = "Poll at refreshIntervalSeconds; counts across services are eventually consistent.")
    public ResponseEntity<Summary> summary(@PathVariable String surveyId) { return response(service.summary(surveyId)); }
    @GetMapping("/{surveyId}/questions")
    @Operation(summary = "Chart-ready question results", description = "Anonymous results are suppressed below the configured minimum. Percentages use answered submissions; multiple choice can exceed 100% in total.")
    public ResponseEntity<Questions> questions(@PathVariable String surveyId) { return response(service.questions(surveyId)); }
    @GetMapping("/{surveyId}/questions/{questionId}/answers")
    @Operation(summary = "Paginated written answers", description = "TEXT/TEXTAREA only. Zero-based page; size 1–100. No identities or submission timestamps are returned.")
    public ResponseEntity<TextAnswers> answers(@PathVariable String surveyId, @PathVariable String questionId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return response(service.answers(surveyId, questionId, page, size));
    }
    private <T> ResponseEntity<T> response(T body) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body); }
}
