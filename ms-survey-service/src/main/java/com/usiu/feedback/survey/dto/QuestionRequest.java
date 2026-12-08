package com.usiu.feedback.survey.dto;

import java.util.List;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import com.usiu.feedback.survey.model.QuestionType;

public record QuestionRequest(
        String id,
        @NotBlank String text,
        @NotNull QuestionType type,
        boolean required,
        int order,
        List<@NotBlank String> options,
        Integer minRating,
        Integer maxRating) {}
