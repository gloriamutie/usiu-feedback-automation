package com.usiu.feedback.response.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

// Participation only: no answer/response ID, recipient ID, or timestamp to join to answers.
@Document(collection = "submission_fingerprints")
public record SubmissionFingerprint(@Id String id, String surveyId) {}
