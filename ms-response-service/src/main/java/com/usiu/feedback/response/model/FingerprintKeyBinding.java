package com.usiu.feedback.response.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "privacy_metadata")
public record FingerprintKeyBinding(@Id String id, String keyCheck) {}
