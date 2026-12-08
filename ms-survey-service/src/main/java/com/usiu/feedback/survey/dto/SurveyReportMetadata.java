package com.usiu.feedback.survey.dto;
import java.time.Instant;
import java.util.List;
public record SurveyReportMetadata(String surveyId, String title, String description, String department,
        String status, Instant startDate, Instant endDate, SurveySettingsDto settings,
        List<QuestionResponse> questions, long totalRecipients, long sent, long failed,
        long pendingDelivery, long completedInvitations) {}
