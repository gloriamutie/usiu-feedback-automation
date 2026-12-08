package com.usiu.feedback.response.service;
import java.time.*;
import java.util.*;
import org.bson.Document;
import org.junit.jupiter.api.*;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.model.QuestionType;
import com.usiu.feedback.response.repository.ReportRepository;
import com.usiu.feedback.response.exception.ApiException;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class SurveyReportServiceTest {
    final ReportSurveyClient client = mock(ReportSurveyClient.class);
    final ReportRepository repository = mock(ReportRepository.class);
    final Clock clock = Clock.fixed(Instant.parse("2026-11-23T12:00:00Z"), ZoneOffset.UTC);
    final SurveyReportService service = new SurveyReportService(client, repository, clock, 5, 15);
    final List<QuestionDefinition> definitions = List.of(
        new QuestionDefinition("rating", "Rate", QuestionType.RATING, true, 1, List.of(), 1, 5),
        new QuestionDefinition("multi", "Choose", QuestionType.MULTIPLE_CHOICE, false, 2, List.of("A", "B"), null, null),
        new QuestionDefinition("text", "Comment", QuestionType.TEXTAREA, false, 3, List.of(), null, null));
    void setup(boolean anonymous, long total) {
        when(client.get("s")).thenReturn(new SurveyReportMetadata("s", "Title", null, "ICT", "ACTIVE", null, null,
                new SurveySettingsDto(anonymous, false, true, "Thanks"), definitions, 10, 8, 1, 1, 6));
        when(repository.submissions("s")).thenReturn(total);
    }
    Document count(String id, Object value, long count) {
        var key = new Document("questionId", id);
        if (value != null) key.append("value", value);
        return new Document("_id", key).append("count", count);
    }
    @Test void participationUsesInvitationsAndKeepsSubmissionsSeparate() {
        setup(false, 12);
        var result = service.summary("s");
        assertThat(result.participationPercentage()).isEqualTo(60);
        assertThat(result.totalSubmissions()).isEqualTo(12);
        assertThat(result.pendingInvitations()).isEqualTo(4);
        assertThat(result.generatedAt()).isEqualTo(clock.instant());
    }
    @Test void anonymousSmallSurveyDoesNotReadAnswerValues() {
        setup(true, 4);
        assertThat(service.questions("s").resultsSuppressed()).isTrue();
        verify(repository, never()).counts(anyString(), anyList(), anyBoolean());
    }
    @Test void ratingsAndMultipleChoiceUseAnsweredDenominator() {
        setup(false, 10);
        when(repository.counts(eq("s"), anyList(), eq(false))).thenReturn(List.of(
                count("rating", null, 5), count("multi", null, 5)));
        when(repository.counts(eq("s"), anyList(), eq(true))).thenReturn(List.of(
                count("rating", 4, 2), count("rating", 5, 3), count("multi", List.of("A", "B"), 5)));
        var result = service.questions("s").questions();
        assertThat(result.getFirst().average()).isEqualTo(4.6);
        assertThat(result.getFirst().minimum()).isEqualTo(4);
        assertThat(result.getFirst().maximum()).isEqualTo(5);
        assertThat(result.getFirst().skippedCount()).isEqualTo(5);
        assertThat(result.get(1).distribution()).allSatisfy(b -> assertThat(b.percentage()).isEqualTo(100));
    }
    @Test void anonymousSparseOptionalQuestionIsSuppressed() {
        setup(true, 10);
        when(repository.counts(eq("s"), anyList(), eq(false))).thenReturn(List.of(count("text", null, 2)));
        assertThat(service.questions("s").questions().get(2).resultsSuppressed()).isTrue();
        assertThat(service.answers("s", "text", 0, 20).resultsSuppressed()).isTrue();
        verify(repository, never()).text(anyString(), anyString(), anyInt(), anyInt());
    }
    @Test void textPagesOnlyReturnStringsAndRejectInvalidParameters() {
        setup(false, 6);
        when(repository.counts("s", List.of("text"), false)).thenReturn(List.of(count("text", null, 6)));
        when(repository.text("s", "text", 1, 5)).thenReturn(List.of("Better Wi-Fi"));
        var result = service.answers("s", "text", 1, 5);
        assertThat(result.totalPages()).isEqualTo(2);
        assertThat(result.answers()).containsExactly("Better Wi-Fi");
        assertThatThrownBy(() -> service.answers("s", "text", -1, 20)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.answers("s", "text", 0, 101)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.answers("s", "rating", 0, 20)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.answers("s", "unknown", 0, 20)).isInstanceOf(ApiException.class);
    }
    @Test void zeroRecipientsDoesNotDivideByZero() {
        when(client.get("empty")).thenReturn(new SurveyReportMetadata("empty", "Empty", null, null, "DRAFT", null, null,
                new SurveySettingsDto(false, false, false, null), List.of(), 0, 0, 0, 0, 0));
        assertThat(service.summary("empty").participationPercentage()).isZero();
    }
}
