package com.usiu.feedback.survey.controller;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.usiu.feedback.survey.dto.SurveyReportMetadata;
import com.usiu.feedback.survey.service.SurveyReportMetadataService;
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/v1/surveys")
public class SurveyReportMetadataController {
    private final SurveyReportMetadataService service;
    @GetMapping("/{surveyId}/report-metadata")
    public ResponseEntity<SurveyReportMetadata> get(@PathVariable String surveyId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.get(surveyId));
    }
}
