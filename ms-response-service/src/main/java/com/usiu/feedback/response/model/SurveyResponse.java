package com.usiu.feedback.response.model;

import java.time.Instant;
import java.util.List;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Document(collection = "survey_responses")
public class SurveyResponse {
    @Id private String id;
    @Indexed(name = "response_survey_id")
    private String surveyId;
    // Non-anonymous surveys only. Null fields are omitted from BSON by Spring Data.
    private String recipientId;
    private List<Answer> answers;
    private Instant submittedAt;
    // No invitation fingerprint, duplicate key, or completion reference belongs here.
}
