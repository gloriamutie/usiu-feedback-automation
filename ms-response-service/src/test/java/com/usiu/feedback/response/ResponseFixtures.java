package com.usiu.feedback.response;

import java.util.List;
import java.time.Instant;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.model.QuestionType;

public final class ResponseFixtures {
    public static final Instant NOW = Instant.parse("2026-11-08T12:00:00Z");
    private ResponseFixtures() {}
    public static SurveyDefinition survey(boolean multiple) {
        return new SurveyDefinition("survey-1", "recipient-1", "Feedback", "Description", List.of(
                question("text", QuestionType.TEXT), question("textarea", QuestionType.TEXTAREA),
                question("single", QuestionType.SINGLE_CHOICE), question("multi", QuestionType.MULTIPLE_CHOICE),
                question("rating", QuestionType.RATING), question("yesno", QuestionType.YES_NO)),
                new SurveySettingsDto(true, multiple, true, "Thank you for your feedback."));
    }
    public static QuestionDefinition question(String id, QuestionType type) {
        return new QuestionDefinition(id, id, type, true, 1, List.of("A", "B"), 1, 5);
    }
    public static SubmissionRequest valid() {
        return new SubmissionRequest(List.of(new AnswerRequest("text", "ICT Support"),
                new AnswerRequest("textarea", "Improve response time"), new AnswerRequest("single", "A"),
                new AnswerRequest("multi", List.of("A", "B")), new AnswerRequest("rating", 4), new AnswerRequest("yesno", false)));
    }
}
