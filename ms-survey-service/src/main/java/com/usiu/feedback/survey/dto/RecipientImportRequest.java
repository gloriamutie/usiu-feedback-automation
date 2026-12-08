package com.usiu.feedback.survey.dto;

import java.util.List;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RecipientImportRequest(@NotNull @Size(max = 10000) List<String> emails) {}
