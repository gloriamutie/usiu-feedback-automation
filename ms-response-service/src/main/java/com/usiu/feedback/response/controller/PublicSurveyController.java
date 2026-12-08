package com.usiu.feedback.response.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.service.ResponseService;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/public/surveys")
public class PublicSurveyController {
    private final ResponseService service;

    @GetMapping("/{token}")
    public ResponseEntity<PublicSurveyResponse> get(@PathVariable String token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.getSurvey(token));
    }

    @PostMapping("/{token}/responses")
    public ResponseEntity<SubmissionResponse> submit(@PathVariable String token, @Valid @RequestBody SubmissionRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.submit(token, request));
    }
}
