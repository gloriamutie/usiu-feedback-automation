package com.usiu.feedback.response.dto;
import java.time.Instant;
import java.util.List;
import com.usiu.feedback.response.model.QuestionType;
public final class SurveyReport {
    private SurveyReport() {}
    public record Summary(String surveyId, String title, String description, String department,
            String status, Instant startDate, Instant endDate, boolean anonymous, boolean allowMultipleResponses,
            long totalRecipients, long sent, long failed, long pendingDelivery, long completedInvitations,
            long pendingInvitations, long totalSubmissions, double participationPercentage,
            boolean resultsSuppressed, int minimumResponses, Instant generatedAt, int refreshIntervalSeconds) {}
    public record Bucket(Object value, long count, double percentage) {}
    public record Question(String questionId, String text, QuestionType type, int order,
            boolean resultsSuppressed, long answeredCount, long skippedCount, List<Bucket> distribution,
            Double average, Double minimum, Double maximum, long unrecognizedAnswerCount) {}
    public record Questions(String surveyId, boolean resultsSuppressed, int minimumResponses,
            List<Question> questions, Instant generatedAt, int refreshIntervalSeconds) {}
    // No recipient IDs, response IDs, exact submission timestamps, or cross-question joins.
    public record TextAnswers(String surveyId, String questionId, int page, int size, long totalElements,
            long totalPages, boolean resultsSuppressed, List<String> answers) {}
}
