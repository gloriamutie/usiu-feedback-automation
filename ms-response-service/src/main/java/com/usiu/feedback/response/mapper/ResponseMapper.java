package com.usiu.feedback.response.mapper;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.model.Answer;
import com.usiu.feedback.response.model.SurveyResponse;

@Component
public class ResponseMapper {
    public PublicSurveyResponse toPublic(SurveyDefinition survey) {
        return new PublicSurveyResponse(survey.surveyId(), survey.title(), survey.description(), survey.questions(), survey.settings());
    }

    public SurveyResponse toEntity(SurveyDefinition survey, SubmissionRequest request, Instant submittedAt) {
        var response = new SurveyResponse();
        response.setSurveyId(survey.surveyId());
        response.setRecipientId(survey.settings().anonymous() ? null : survey.recipientId());
        response.setAnswers(request.answers().stream().map(a -> new Answer(a.questionId(),
                a.value() instanceof List<?> list ? List.copyOf(list) : a.value())).toList());
        response.setSubmittedAt(submittedAt);
        return response;
    }
}
