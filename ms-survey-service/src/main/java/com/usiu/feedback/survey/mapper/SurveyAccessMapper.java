package com.usiu.feedback.survey.mapper;

import java.util.List;
import org.springframework.stereotype.Component;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.model.Survey;
import com.usiu.feedback.survey.model.SurveySettings;

@Component
public class SurveyAccessMapper {
    public SurveyAccessResponse toResponse(Survey survey, String recipientId) {
        var settings = survey.getSettings() == null ? new SurveySettings(false, false, false, null) : survey.getSettings();
        var questions = survey.getQuestions().stream().map(q -> new QuestionResponse(q.getId(),
                q.getText(), q.getType(), q.isRequired(), q.getOrder(),
                q.getOptions() == null ? List.of() : List.copyOf(q.getOptions()), q.getMinRating(), q.getMaxRating())).toList();
        return new SurveyAccessResponse(survey.getId(), recipientId, survey.getTitle(), survey.getDescription(),
                questions, new SurveySettingsDto(settings.anonymous(), settings.allowMultipleResponses(),
                        settings.showThankYouMessage(), settings.thankYouMessage()));
    }
}
