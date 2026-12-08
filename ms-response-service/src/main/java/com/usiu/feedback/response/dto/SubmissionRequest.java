package com.usiu.feedback.response.dto;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record SubmissionRequest(@NotNull List<@NotNull @Valid AnswerRequest> answers) {}
