package com.usiu.feedback.survey.dto;

import java.util.List;
import com.usiu.feedback.survey.model.QuestionType;

public record QuestionResponse(String id, String text, QuestionType type,
        boolean required, int order, List<String> options, Integer minRating, Integer maxRating) {}
