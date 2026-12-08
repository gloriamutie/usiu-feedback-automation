package com.usiu.feedback.response.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

// Temporary outbox: random ID and token hash only; never an answer/response/recipient ID.
@Document(collection = "completion_notifications")
public record CompletionNotification(@Id String id, String tokenFingerprint) {}
