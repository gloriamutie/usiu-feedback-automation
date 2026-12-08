package com.usiu.feedback.survey.mapper;

import org.springframework.stereotype.Component;
import com.usiu.feedback.survey.dto.SurveyRecipientResponse;
import com.usiu.feedback.survey.model.SurveyRecipient;

@Component
public class SurveyRecipientMapper {
    public SurveyRecipientResponse toResponse(SurveyRecipient recipient) {
        return new SurveyRecipientResponse(recipient.getId(), recipient.getSurveyId(), recipient.getEmail(),
                recipient.getDeliveryStatus(), recipient.getResponseStatus(), recipient.getSentAt(),
                recipient.getRespondedAt(), recipient.getCreatedAt());
    }
}
