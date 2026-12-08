package com.usiu.feedback.response.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.model.QuestionType;
import static com.usiu.feedback.response.ResponseFixtures.*;
import static org.assertj.core.api.Assertions.*;

class AnswerValidationServiceTest {
    private final AnswerValidationService service = new AnswerValidationService();

    @Test void validatesAllSupportedTypesIncludingFalseBoolean() { assertThatCode(() -> service.validate(survey(false), valid())).doesNotThrowAnyException(); }

    private SurveyDefinition only(QuestionDefinition q) {
        return new SurveyDefinition("s", "r", "title", null, List.of(q), survey(false).settings());
    }

    static Stream<Arguments> invalidValues() {
        return Stream.of(Arguments.of(QuestionType.TEXT, 4), Arguments.of(QuestionType.TEXTAREA, true),
                Arguments.of(QuestionType.TEXT, " "), Arguments.of(QuestionType.SINGLE_CHOICE, "C"),
                Arguments.of(QuestionType.SINGLE_CHOICE, List.of("A")), Arguments.of(QuestionType.MULTIPLE_CHOICE, "A"),
                Arguments.of(QuestionType.MULTIPLE_CHOICE, List.of("C")), Arguments.of(QuestionType.MULTIPLE_CHOICE, List.of(1)),
                Arguments.of(QuestionType.MULTIPLE_CHOICE, List.of("A", "A")), Arguments.of(QuestionType.MULTIPLE_CHOICE, List.of()),
                Arguments.of(QuestionType.RATING, "4"), Arguments.of(QuestionType.RATING, 0), Arguments.of(QuestionType.RATING, 6),
                Arguments.of(QuestionType.RATING, Double.NaN), Arguments.of(QuestionType.YES_NO, "true"),
                Arguments.of(QuestionType.YES_NO, 1), Arguments.of(QuestionType.TEXT, Map.of("nested", "value")));
    }

    @ParameterizedTest @MethodSource("invalidValues")
    void rejectsWrongTypeOrInvalidValue(QuestionType type, Object value) {
        assertThatThrownBy(() -> service.validate(only(question("q", type)), new SubmissionRequest(List.of(new AnswerRequest("q", value)))))
                .isInstanceOf(ApiException.class).satisfies(e -> assertThat(((ApiException)e).status()).isEqualTo(400));
    }

    @Test void ratingBoundsAreInclusiveAndDecimalsAreSupported() {
        for (Number value : List.<Number>of(1, 5, 2.5, new java.math.BigDecimal("3.75"))) {
            assertThatCode(() -> service.validate(only(question("q", QuestionType.RATING)),
                    new SubmissionRequest(List.of(new AnswerRequest("q", value))))).doesNotThrowAnyException();
        }
    }

    @Test void rejectsUnknownDuplicateAndMissingRequiredAnswers() {
        var definition = only(question("q", QuestionType.TEXT));
        for (var answers : List.of(List.<AnswerRequest>of(), List.of(new AnswerRequest("unknown", "value")),
                List.of(new AnswerRequest("q", "a"), new AnswerRequest("q", "b")))) {
            assertThatThrownBy(() -> service.validate(definition, new SubmissionRequest(answers))).isInstanceOf(ApiException.class);
        }
    }

    @Test void optionalQuestionsMayBeOmittedOrHaveEmptyTextOrEmptyChoices() {
        for (var type : List.of(QuestionType.TEXT, QuestionType.MULTIPLE_CHOICE)) {
            var q = new QuestionDefinition("q", "Optional", type, false, 1, List.of("A"), null, null);
            assertThatCode(() -> service.validate(only(q), new SubmissionRequest(List.of()))).doesNotThrowAnyException();
            Object empty = type == QuestionType.TEXT ? "" : List.of();
            assertThatCode(() -> service.validate(only(q), new SubmissionRequest(List.of(new AnswerRequest("q", empty))))).doesNotThrowAnyException();
        }
    }
}
