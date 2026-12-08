package com.usiu.feedback.response.service;
import java.time.Clock;
import java.util.*;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.dto.SurveyReport.*;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.model.QuestionType;
import com.usiu.feedback.response.repository.ReportRepository;
@Service
public class SurveyReportService {
    private final ReportSurveyClient client;
    private final ReportRepository repository;
    private final Clock clock;
    private final int minimum;
    private final int refresh;
    public SurveyReportService(ReportSurveyClient client, ReportRepository repository, Clock clock,
            @Value("${feedback.reporting.anonymous-minimum-responses:5}") int minimum,
            @Value("${feedback.reporting.refresh-interval-seconds:15}") int refresh) {
        if (minimum < 1 || refresh < 5) throw new IllegalArgumentException("Reporting minimum must be >= 1 and refresh >= 5 seconds");
        this.client = client; this.repository = repository; this.clock = clock;
        this.minimum = minimum; this.refresh = refresh;
    }
    public Summary summary(String id) {
        var m = client.get(id);
        long total = repository.submissions(id);
        return new Summary(id, m.title(), m.description(), m.department(), m.status(), m.startDate(), m.endDate(),
                m.settings().anonymous(), m.settings().allowMultipleResponses(), m.totalRecipients(), m.sent(),
                m.failed(), m.pendingDelivery(), m.completedInvitations(),
                Math.max(0, m.totalRecipients() - m.completedInvitations()), total,
                percent(m.completedInvitations(), m.totalRecipients()), suppressed(m, total), minimum,
                clock.instant(), refresh);
    }
    public Questions questions(String id) {
        var m = client.get(id);
        long total = repository.submissions(id);
        if (suppressed(m, total)) return new Questions(id, true, minimum, List.of(), clock.instant(), refresh);
        var numericIds = m.questions().stream().filter(q -> !text(q)).map(QuestionDefinition::id).toList();
        var values = numericIds.isEmpty() ? List.<Document>of() : repository.counts(id, numericIds, true);
        var answered = repository.counts(id, m.questions().stream().map(QuestionDefinition::id).toList(), false);
        var result = m.questions().stream().sorted(Comparator.comparingInt(QuestionDefinition::order))
                .map(q -> question(q, total, answered, values, m.settings().anonymous())).toList();
        return new Questions(id, false, minimum, result, clock.instant(), refresh);
    }
    private Question question(QuestionDefinition q, long total, List<Document> answered, List<Document> values, boolean anonymous) {
        long count = answered.stream().filter(d -> q.id().equals(d.get("_id", Document.class).getString("questionId")))
                .mapToLong(d -> ((Number)d.get("count")).longValue()).sum();
        // Suppress sparsely answered optional questions independently of the overall survey threshold.
        if (anonymous && count < minimum) return new Question(q.id(), q.text(), q.type(), q.order(),
                true, 0, 0, List.of(), null, null, null, 0);
        Map<Object, Long> buckets = new LinkedHashMap<>();
        if (q.options() != null) q.options().forEach(o -> buckets.put(o, 0L));
        if (q.type() == QuestionType.YES_NO) { buckets.put(true, 0L); buckets.put(false, 0L); }
        long numericCount = 0, unknown = 0; double sum = 0;
        Double min = null, max = null;
        for (var d : values) {
            var key = d.get("_id", Document.class);
            if (!q.id().equals(key.getString("questionId"))) continue;
            Object value = key.get("value"); long n = ((Number)d.get("count")).longValue();
            if (q.type() == QuestionType.RATING && value instanceof Number number) {
                double rating = number.doubleValue();
                if (q.minRating() == null || q.maxRating() == null || rating < q.minRating() || rating > q.maxRating()) { unknown += n; continue; }
                buckets.merge(rating, n, Long::sum); numericCount += n; sum += rating * n;
                min = min == null ? rating : Math.min(min, rating); max = max == null ? rating : Math.max(max, rating);
            } else if (q.type() == QuestionType.MULTIPLE_CHOICE && value instanceof List<?> list) {
                for (Object option : new LinkedHashSet<>(list)) {
                    if (buckets.containsKey(option)) buckets.merge(option, n, Long::sum); else unknown += n;
                }
            } else if (buckets.containsKey(value)) buckets.merge(value, n, Long::sum);
            else unknown += n;
        }
        var distribution = buckets.entrySet().stream()
                .map(e -> new Bucket(e.getKey(), e.getValue(), percent(e.getValue(), count))).toList();
        return new Question(q.id(), q.text(), q.type(), q.order(), false, count, Math.max(0, total-count), distribution,
                numericCount == 0 ? null : sum / numericCount, min, max, unknown);
    }
    public TextAnswers answers(String id, String questionId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new ApiException(400, "page must be >= 0 and size between 1 and 100");
        var m = client.get(id);
        var q = m.questions().stream().filter(question -> question.id().equals(questionId)).findFirst()
                .orElseThrow(() -> new ApiException(404, "Question not found"));
        if (!text(q)) throw new ApiException(400, "Written answers are available only for TEXT and TEXTAREA questions");
        long count = repository.counts(id, List.of(questionId), false).stream()
                .mapToLong(d -> ((Number)d.get("count")).longValue()).sum();
        if (suppressed(m, repository.submissions(id)) || (m.settings().anonymous() && count < minimum))
            return new TextAnswers(id, questionId, page, size, 0, 0, true, List.of());
        return new TextAnswers(id, questionId, page, size, count, (count + size - 1) / size,
                false, repository.text(id, questionId, page, size));
    }
    private boolean suppressed(SurveyReportMetadata m, long total) { return m.settings().anonymous() && total < minimum; }
    private boolean text(QuestionDefinition q) { return q.type() == QuestionType.TEXT || q.type() == QuestionType.TEXTAREA; }
    private static double percent(long count, long total) { return total == 0 ? 0 : Math.round(count * 10000.0 / total) / 100.0; }
}
