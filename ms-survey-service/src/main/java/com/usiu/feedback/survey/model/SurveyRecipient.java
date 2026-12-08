package com.usiu.feedback.survey.model;

import java.time.Instant;
import lombok.Data;
import lombok.ToString;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Document(collection = "survey_recipients")
@CompoundIndex(name = "survey_email_unique", def = "{'surveyId': 1, 'email': 1}", unique = true)
public class SurveyRecipient {
    @Id
    private String id;
    @Indexed(name = "recipient_survey_id")
    private String surveyId;
    private String email;
    @Indexed(name = "recipient_token_hash_unique", unique = true)
    @ToString.Exclude
    private String tokenHash;
    private DeliveryStatus deliveryStatus;
    private ResponseStatus responseStatus;
    private Instant sentAt;
    private Instant respondedAt;
    private Instant createdAt;
    // Internal atomic claim; never exposed through recipient DTOs.
    private boolean invitationInProgress;
}
