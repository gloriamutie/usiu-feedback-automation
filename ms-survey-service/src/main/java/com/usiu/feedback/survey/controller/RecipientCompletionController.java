package com.usiu.feedback.survey.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.usiu.feedback.survey.service.RecipientCompletionService;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/v1/recipients")
public class RecipientCompletionController {
    private final RecipientCompletionService service;

    @PostMapping("/{recipientId}/completed")
    public ResponseEntity<Void> complete(@PathVariable String recipientId) {
        service.complete(recipientId);
        return ResponseEntity.noContent().build();
    }
}
