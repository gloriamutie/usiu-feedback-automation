package com.usiu.feedback.survey.dto;

import java.time.Instant;
import com.usiu.feedback.survey.model.AudienceSelection;
import com.usiu.feedback.survey.model.TargetSource;
import java.util.List;
import com.usiu.feedback.survey.model.SurveyStatus;

public record SurveyResponse(String id, String title, String description, String department,
        SurveyStatus status, List<QuestionResponse> questions, SurveySettingsDto settings,
        Instant startDate, Instant endDate, String createdBy, Instant createdAt, Instant updatedAt,
        AudienceSelection audienceSelection, TargetSource targetSource) {}
