package com.usiu.feedback.survey.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.usiu.feedback.survey.dto.SurveyAccessResponse;
import com.usiu.feedback.survey.service.SurveyAccessService;

@RestController
@RequestMapping("/internal/v1/survey-access")
@RequiredArgsConstructor
public class SurveyAccessController {
    private final SurveyAccessService service;

    @GetMapping("/{token}")
    public ResponseEntity<SurveyAccessResponse> validate(@PathVariable String token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.validate(token));
    }
}
