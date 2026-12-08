package com.usiu.feedback.response.service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.exception.ApiException;

@Service
public class AnswerValidationService {
    public void validate(SurveyDefinition survey, SubmissionRequest request) {
        Map<String, QuestionDefinition> questions = new HashMap<>();
        for (QuestionDefinition question : survey.questions()) {
            if (question == null || question.id() == null || question.type() == null
                    || questions.put(question.id(), question) != null) {
                throw new ApiException(502, "Survey service returned invalid questions");
            }
        }
        HashSet<String> answered = new HashSet<>();
        for (AnswerRequest answer : request.answers()) {
            QuestionDefinition question = questions.get(answer.questionId());
            if (question == null) invalid("Answer references an unknown question");
            if (!answered.add(answer.questionId())) invalid("Duplicate question answers are not allowed");
            Object value = answer.value();
            if (value == null) invalid("Answer values must not be null");
            switch (question.type()) {
                case TEXT, TEXTAREA -> {
                    if (!(value instanceof String)) invalid("Text answers must be strings");
                    if (question.required() && ((String) value).isBlank()) invalid("Required text answers must not be blank");
                }
                case YES_NO -> { if (!(value instanceof Boolean)) invalid("YES_NO answers must be boolean"); }
                case SINGLE_CHOICE -> {
                    if (!(value instanceof String) || question.options() == null || !question.options().contains(value)) {
                        invalid("SINGLE_CHOICE answer must match a configured option");
                    }
                }
                case MULTIPLE_CHOICE -> {
                    if (!(value instanceof List<?>)) invalid("MULTIPLE_CHOICE answer must be a list of strings");
                    List<?> selected = (List<?>) value;
                    if (question.required() && selected.isEmpty()) invalid("Required choices must not be empty");
                    if (selected.stream().anyMatch(v -> !(v instanceof String) || question.options() == null || !question.options().contains(v))) {
                        invalid("MULTIPLE_CHOICE answers must match configured options");
                    }
                    if (new HashSet<>(selected).size() != selected.size()) invalid("Duplicate choices are not allowed");
                }
                case RATING -> {
                    if (!(value instanceof Number)) invalid("RATING answers must be numeric");
                    if (question.minRating() == null || question.maxRating() == null) {
                        throw new ApiException(502, "Survey service returned invalid rating bounds");
                    }
                    try {
                        BigDecimal rating = new BigDecimal(value.toString());
                        if (rating.compareTo(BigDecimal.valueOf(question.minRating())) < 0
                                || rating.compareTo(BigDecimal.valueOf(question.maxRating())) > 0) {
                            invalid("RATING answer is outside the configured range");
                        }
                    } catch (NumberFormatException exception) { invalid("RATING answers must be finite numbers"); }
                }
            }
        }
        if (questions.values().stream().anyMatch(q -> q.required() && !answered.contains(q.id()))) {
            invalid("All required questions must be answered");
        }
    }

    private void invalid(String message) { throw new ApiException(400, message); }
}
