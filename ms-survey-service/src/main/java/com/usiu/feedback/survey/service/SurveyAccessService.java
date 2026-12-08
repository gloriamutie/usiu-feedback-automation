package com.usiu.feedback.survey.service;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.usiu.feedback.survey.dto.SurveyAccessResponse;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.mapper.SurveyAccessMapper;
import com.usiu.feedback.survey.model.ResponseStatus;
import com.usiu.feedback.survey.model.SurveyStatus;
import com.usiu.feedback.survey.repository.*;

@Service
@RequiredArgsConstructor
public class SurveyAccessService {
    private final SurveyRecipientRepository recipients;
    private final SurveyRepository surveys;
    private final RecipientTokenService tokens;
    private final SurveyAccessMapper mapper;
    private final Clock clock;

    public SurveyAccessResponse validate(String token) {
        if (token == null || token.isBlank()) throw invalidToken();
        var recipient = recipients.findByTokenHash(tokens.hash(token)).orElseThrow(this::invalidToken);
        var survey = surveys.findById(recipient.getSurveyId()).orElseThrow(this::invalidToken);
        var now = clock.instant();
        if (survey.getStatus() != SurveyStatus.ACTIVE
                || (survey.getStartDate() != null && survey.getStartDate().isAfter(now))
                || (survey.getEndDate() != null && !survey.getEndDate().isAfter(now))) {
            throw new SurveyUnavailableException("Survey is not active or is outside its response period");
        }
        boolean allowMultiple = survey.getSettings() != null && survey.getSettings().allowMultipleResponses();
        if (!allowMultiple && recipient.getResponseStatus() == ResponseStatus.COMPLETED) {
            throw new SurveyResponseCompletedException("A response has already been completed for this invitation");
        }
        return mapper.toResponse(survey, recipient.getId());
    }

    private SurveyAccessNotFoundException invalidToken() {
        return new SurveyAccessNotFoundException("Invalid survey access token");
    }
}
