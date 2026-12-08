package com.usiu.feedback.survey.dto;

import java.time.Instant;
import com.usiu.feedback.survey.model.AudienceSelection;
import com.usiu.feedback.survey.model.TargetSource;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record SurveyRequest(
        @NotBlank String title,
        String description,
        String department,
        List<@NotNull @Valid QuestionRequest> questions,
        @Valid SurveySettingsDto settings,
        Instant startDate,
        Instant endDate,
        String createdBy,
        AudienceSelection audienceSelection,
        TargetSource targetSource) {}
