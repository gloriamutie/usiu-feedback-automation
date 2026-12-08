package com.usiu.feedback.response.dto;

import java.util.List;
import com.usiu.feedback.response.model.QuestionType;

public record QuestionDefinition(String id, String text, QuestionType type, boolean required,
        int order, List<String> options, Integer minRating, Integer maxRating) {}
