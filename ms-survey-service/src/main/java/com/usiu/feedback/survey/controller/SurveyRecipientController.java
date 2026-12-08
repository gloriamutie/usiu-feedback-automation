package com.usiu.feedback.survey.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import com.usiu.feedback.survey.dto.RecipientImportRequest;
import com.usiu.feedback.survey.dto.RecipientImportResponse;
import com.usiu.feedback.survey.service.SurveyRecipientService;

@RestController
@RequestMapping("/api/v1/surveys/{surveyId}/recipients")
@RequiredArgsConstructor
public class SurveyRecipientController {
    private final SurveyRecipientService service;

    @PostMapping
    public RecipientImportResponse addManual(@PathVariable String surveyId,
            @Valid @RequestBody RecipientImportRequest request) {
        return service.addManual(surveyId, request);
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RecipientImportResponse upload(@PathVariable String surveyId, @RequestPart("file") MultipartFile file) {
        return service.addCsv(surveyId, file);
    }
}
