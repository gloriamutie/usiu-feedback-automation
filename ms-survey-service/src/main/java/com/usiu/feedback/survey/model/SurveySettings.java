package com.usiu.feedback.survey.model;

public record SurveySettings(boolean anonymous, boolean allowMultipleResponses,
        boolean showThankYouMessage, String thankYouMessage) {}
