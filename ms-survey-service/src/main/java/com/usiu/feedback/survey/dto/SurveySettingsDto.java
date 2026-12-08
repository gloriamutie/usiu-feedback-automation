package com.usiu.feedback.survey.dto;

public record SurveySettingsDto(boolean anonymous, boolean allowMultipleResponses,
        boolean showThankYouMessage, String thankYouMessage) {}
