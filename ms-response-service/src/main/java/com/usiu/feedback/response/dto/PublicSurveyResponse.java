package com.usiu.feedback.response.dto;

import java.util.List;

public record PublicSurveyResponse(String surveyId, String title, String description,
        List<QuestionDefinition> questions, SurveySettingsDto settings) {}
