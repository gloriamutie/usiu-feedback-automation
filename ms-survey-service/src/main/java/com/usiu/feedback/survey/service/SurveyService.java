package com.usiu.feedback.survey.service;

import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.mapper.SurveyMapper;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.SurveyRepository;

@Service
@RequiredArgsConstructor
public class SurveyService {
    private final SurveyRepository repository;
    private final SurveyMapper mapper;
    private final Validator validator;
    private final Clock clock;

    public SurveyResponse create(SurveyRequest request) {
        validate(request, null);
        var survey = new Survey();
        mapper.apply(request, survey);
        survey.setStatus(SurveyStatus.DRAFT);
        survey.setCreatedBy(request.createdBy());
        var now = clock.instant();
        survey.setCreatedAt(now);
        survey.setUpdatedAt(now);
        return mapper.toResponse(repository.save(survey));
    }

    public List<SurveyResponse> findAll() {
        return repository.findAll().stream().map(mapper::toResponse).toList();
    }

    public SurveyResponse findById(String id) { return mapper.toResponse(requireSurvey(id)); }

    public SurveyResponse update(String id, SurveyRequest request) {
        var survey = requireSurvey(id);
        validate(request, survey);
        mapper.apply(request, survey);
        // Creation metadata and status are never accepted from updates.
        survey.setUpdatedAt(clock.instant());
        return mapper.toResponse(repository.save(survey));
    }

    public void delete(String id) { repository.delete(requireSurvey(id)); }

    public SurveyResponse publish(String id) {
        var survey = requireSurvey(id);
        if (survey.getStatus() != SurveyStatus.DRAFT) {
            throw new SurveyConflictException("Only draft surveys can be published");
        }
        if (survey.getQuestions().isEmpty()) {
            throw new InvalidSurveyException("A survey must contain at least one question before publishing");
        }
        var now = clock.instant();
        if (survey.getEndDate() != null && !survey.getEndDate().isAfter(now)) {
            throw new InvalidSurveyException("A survey whose endDate has passed cannot be published");
        }
        survey.setStatus(survey.getStartDate() != null && survey.getStartDate().isAfter(now)
                ? SurveyStatus.SCHEDULED : SurveyStatus.ACTIVE);
        survey.setUpdatedAt(now);
        return mapper.toResponse(repository.save(survey));
    }

    public SurveyResponse close(String id) {
        var survey = requireSurvey(id);
        if (survey.getStatus() != SurveyStatus.ACTIVE && survey.getStatus() != SurveyStatus.SCHEDULED) {
            throw new SurveyConflictException("Only active or scheduled surveys can be closed");
        }
        survey.setStatus(SurveyStatus.CLOSED);
        survey.setUpdatedAt(clock.instant());
        return mapper.toResponse(repository.save(survey));
    }

    private Survey requireSurvey(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new SurveyNotFoundException("Survey not found: " + id));
    }

    private void validate(SurveyRequest request, Survey existing) {
        var violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new InvalidSurveyException(violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage()).sorted()
                    .collect(Collectors.joining("; ")));
        }
        if (request.targetSource() != null && request.targetSource() != TargetSource.MANUAL
                && request.targetSource() != TargetSource.CSV) {
            throw new InvalidSurveyException("Only MANUAL and CSV target sources are implemented");
        }
        if (request.startDate() != null && request.endDate() != null
                && request.startDate().isAfter(request.endDate())) {
            throw new InvalidSurveyException("startDate cannot be after endDate");
        }
        var questions = request.questions() == null ? List.<QuestionRequest>of() : request.questions();
        Set<String> ids = new HashSet<>();
        Set<String> existingIds = existing == null ? Set.of() : existing.getQuestions().stream()
                .map(Question::getId).collect(Collectors.toSet());
        boolean published = existing != null && existing.getStatus() != SurveyStatus.DRAFT;
        for (var question : questions) {
            if (question.id() != null) {
                if (!ids.add(question.id())) {
                    throw new InvalidSurveyException("Question IDs must be unique");
                }
                if (!existingIds.contains(question.id())) {
                    throw new InvalidSurveyException("Question IDs are generated by the backend; unknown ID: " + question.id());
                }
            } else if (published) {
                throw new SurveyConflictException("Published question IDs must be retained");
            }
            if (published && question.id() != null) {
                var original = existing.getQuestions().stream().filter(q -> q.getId().equals(question.id())).findFirst().orElseThrow();
                var beforeOptions = original.getOptions() == null ? List.<String>of() : original.getOptions();
                var afterOptions = question.options() == null ? List.<String>of() : question.options();
                if (original.getType() != question.type() || !beforeOptions.equals(afterOptions)
                        || !java.util.Objects.equals(original.getMinRating(), question.minRating())
                        || !java.util.Objects.equals(original.getMaxRating(), question.maxRating())) {
                    throw new SurveyConflictException("Published question types, options, and rating bounds cannot change; create a new survey");
                }
            }
            if (question.type() == QuestionType.RATING && (question.minRating() == null
                    || question.maxRating() == null || question.minRating() >= question.maxRating())) {
                throw new InvalidSurveyException("RATING questions require minRating < maxRating");
            }
            if ((question.type() == QuestionType.SINGLE_CHOICE || question.type() == QuestionType.MULTIPLE_CHOICE)
                    && (question.options() == null || question.options().isEmpty())) {
                throw new InvalidSurveyException("Choice questions require options");
            }
        }
        if (published && !ids.equals(existingIds)) {
            throw new SurveyConflictException("Questions cannot be added, removed, or assigned new IDs after publishing");
        }
    }
}
