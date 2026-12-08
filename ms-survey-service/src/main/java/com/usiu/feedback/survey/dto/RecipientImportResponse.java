package com.usiu.feedback.survey.dto;

import java.util.List;

public record RecipientImportResponse(int added, int duplicates, int ignoredBlank,
        List<SurveyRecipientResponse> recipients) {}
