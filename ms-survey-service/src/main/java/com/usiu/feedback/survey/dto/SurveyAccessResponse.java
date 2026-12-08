package com.usiu.feedback.survey.dto;

import java.util.List;

public record SurveyAccessResponse(String surveyId, String recipientId, String title,
        String description, List<QuestionResponse> questions, SurveySettingsDto settings) {}
