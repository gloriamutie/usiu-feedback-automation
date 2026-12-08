package com.usiu.feedback.response.dto;

import java.util.List;

// Contract received from survey-service, not a MongoDB entity.
public record SurveyDefinition(String surveyId, String recipientId, String title, String description,
        List<QuestionDefinition> questions, SurveySettingsDto settings) {}
