package com.usiu.feedback.response.service;

import java.time.Clock;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.mapper.ResponseMapper;

@Service
@RequiredArgsConstructor
public class ResponseService {
    private final SurveyServiceClient surveyClient;
    private final AnswerValidationService answerValidation;
    private final SubmissionStore store;
    private final ResponseMapper mapper;
    private final CompletionNotifier completionNotifier;
    private final Validator validator;
    private final Clock clock;

    public PublicSurveyResponse getSurvey(String token) { return mapper.toPublic(surveyClient.validateToken(token)); }

    public SubmissionResponse submit(String token, SubmissionRequest request) {
        var survey = surveyClient.validateToken(token);
        if (!validator.validate(request).isEmpty()) throw new ApiException(400, "Answers and question IDs/values must be provided");
        answerValidation.validate(survey, request);
        try {
            var notification = store.save(survey, request, token, clock.instant());
            completionNotifier.attempt(notification);
        } catch (DuplicateKeyException exception) {
            throw new ApiException(409, "A response has already been submitted for this invitation");
        }
        var message = survey.settings().showThankYouMessage() && survey.settings().thankYouMessage() != null
                && !survey.settings().thankYouMessage().isBlank() ? survey.settings().thankYouMessage() : "Thank you for your feedback.";
        return new SubmissionResponse(true, message);
    }
}
