package com.usiu.feedback.survey.controller;

import java.net.URI;
import java.util.List;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.service.SurveyService;

@RestController
@RequestMapping("/api/v1/surveys")
@RequiredArgsConstructor
public class SurveyController {
    private final SurveyService service;

    @PostMapping
    public ResponseEntity<SurveyResponse> create(@Valid @RequestBody SurveyRequest request) {
        var survey = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/surveys/" + survey.id())).body(survey);
    }

    @GetMapping
    public List<SurveyResponse> findAll() { return service.findAll(); }

    @GetMapping("/{surveyId}")
    public SurveyResponse findById(@PathVariable String surveyId) { return service.findById(surveyId); }

    @PutMapping("/{surveyId}")
    public SurveyResponse update(@PathVariable String surveyId, @Valid @RequestBody SurveyRequest request) {
        return service.update(surveyId, request);
    }

    @DeleteMapping("/{surveyId}")
    public ResponseEntity<Void> delete(@PathVariable String surveyId) {
        service.delete(surveyId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{surveyId}/publish")
    public SurveyResponse publish(@PathVariable String surveyId) { return service.publish(surveyId); }

    @PostMapping("/{surveyId}/close")
    public SurveyResponse close(@PathVariable String surveyId) { return service.close(surveyId); }
}
