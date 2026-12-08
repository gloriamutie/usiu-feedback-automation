package com.usiu.feedback.survey.model;

import java.time.Instant;
import java.util.List;
import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Document(collection = "surveys")
public class Survey {
    @Id
    private String id;
    private String title;
    private String description;
    private String department;
    private SurveyStatus status;
    private AudienceSelection audienceSelection;
    private TargetSource targetSource;
    // Question and settings objects are embedded in this document, not DBRefs.
    private List<Question> questions;
    private SurveySettings settings;
    private Instant startDate;
    private Instant endDate;
    private String createdBy;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private Long version;
}
