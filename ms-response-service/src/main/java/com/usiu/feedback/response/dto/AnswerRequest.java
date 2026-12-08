package com.usiu.feedback.response.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AnswerRequest(@NotBlank String questionId, @NotNull Object value) {}
