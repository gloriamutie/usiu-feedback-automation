package com.usiu.feedback.response.dto;

public record SurveySettingsDto(boolean anonymous, boolean allowMultipleResponses,
        boolean showThankYouMessage, String thankYouMessage) {}
