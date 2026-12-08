package com.usiu.feedback.survey;

import java.time.Instant;
import java.util.List;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.model.QuestionType;

public final class SurveyFixtures {
    public static final Instant NOW = Instant.parse("2026-11-08T12:00:00Z");
    private SurveyFixtures() {}
    public static QuestionRequest text(String id) {
        return new QuestionRequest(id, "How was the course?", QuestionType.TEXT, true, 1, null, null, null);
    }
    public static SurveyRequest request(List<QuestionRequest> questions) {
        return new SurveyRequest("Course feedback", "Description", "Computing", questions,
                new SurveySettingsDto(true, false, true, "Thank you"), null, null, "lecturer", null, null);
    }
    public static SurveyRequest dates(Instant start, Instant end) {
        var r = request(List.of(text(null)));
        return new SurveyRequest(r.title(), r.description(), r.department(), r.questions(), r.settings(),
                start, end, r.createdBy(), r.audienceSelection(), r.targetSource());
    }
}
