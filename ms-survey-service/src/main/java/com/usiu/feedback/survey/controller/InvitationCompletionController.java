package com.usiu.feedback.survey.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.usiu.feedback.survey.service.RecipientCompletionService;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/v1/survey-access-fingerprints")
public class InvitationCompletionController {
    private final RecipientCompletionService service;

    @PostMapping("/{fingerprint}/completed")
    public ResponseEntity<Void> complete(@PathVariable String fingerprint) {
        service.completeFingerprint(fingerprint);
        return ResponseEntity.noContent().build();
    }
}
