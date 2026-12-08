package com.usiu.feedback.survey.mapper;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.model.*;

@Component
public class SurveyMapper {
    public void apply(SurveyRequest request, Survey survey) {
        survey.setTitle(request.title().trim());
        survey.setAudienceSelection(request.audienceSelection() == null ? AudienceSelection.TARGETED : request.audienceSelection());
        survey.setTargetSource(request.targetSource() == null ? TargetSource.MANUAL : request.targetSource());
        survey.setDescription(request.description());
        survey.setDepartment(request.department());
        survey.setStartDate(request.startDate());
        survey.setEndDate(request.endDate());
        survey.setQuestions(request.questions() == null ? List.of() : request.questions().stream()
                .map(this::toQuestion).toList());
        var settings = request.settings();
        survey.setSettings(settings == null ? new SurveySettings(false, false, false, null)
                : new SurveySettings(settings.anonymous(), settings.allowMultipleResponses(),
                        settings.showThankYouMessage(), settings.thankYouMessage()));
    }

    private Question toQuestion(QuestionRequest request) {
        var question = new Question();
        question.setId(request.id() == null ? UUID.randomUUID().toString() : request.id());
        question.setText(request.text());
        question.setType(request.type());
        question.setRequired(request.required());
        question.setOrder(request.order());
        question.setOptions(request.options() == null ? List.of() : List.copyOf(request.options()));
        question.setMinRating(request.minRating());
        question.setMaxRating(request.maxRating());
        return question;
    }

    public SurveyResponse toResponse(Survey survey) {
        var settings = survey.getSettings();
        return new SurveyResponse(survey.getId(), survey.getTitle(), survey.getDescription(),
                survey.getDepartment(), survey.getStatus(), survey.getQuestions().stream()
                .map(q -> new QuestionResponse(q.getId(), q.getText(), q.getType(), q.isRequired(),
                        q.getOrder(), List.copyOf(q.getOptions()), q.getMinRating(), q.getMaxRating())).toList(),
                new SurveySettingsDto(settings.anonymous(), settings.allowMultipleResponses(),
                        settings.showThankYouMessage(), settings.thankYouMessage()),
                survey.getStartDate(), survey.getEndDate(), survey.getCreatedBy(),
                survey.getCreatedAt(), survey.getUpdatedAt(),
                survey.getAudienceSelection() == null ? AudienceSelection.TARGETED : survey.getAudienceSelection(),
                survey.getTargetSource() == null ? TargetSource.MANUAL : survey.getTargetSource());
    }
}
