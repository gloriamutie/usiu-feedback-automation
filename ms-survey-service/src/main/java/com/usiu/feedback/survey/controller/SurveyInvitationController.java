package com.usiu.feedback.survey.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import com.usiu.feedback.survey.dto.InvitationSendResponse;
import com.usiu.feedback.survey.service.SurveyInvitationService;

@RestController
@RequestMapping("/api/v1/surveys")
@RequiredArgsConstructor
public class SurveyInvitationController {
    private final SurveyInvitationService service;

    @PostMapping("/{surveyId}/send")
    public InvitationSendResponse send(@PathVariable String surveyId) { return service.send(surveyId); }
}
