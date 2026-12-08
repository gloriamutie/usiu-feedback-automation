package com.usiu.feedback.survey.dto;

import java.time.Instant;
import com.usiu.feedback.survey.model.DeliveryStatus;
import com.usiu.feedback.survey.model.ResponseStatus;

public record SurveyRecipientResponse(String id, String surveyId, String email,
        DeliveryStatus deliveryStatus, ResponseStatus responseStatus,
        Instant sentAt, Instant respondedAt, Instant createdAt) {}
