package com.usiu.feedback.survey.service;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.mapper.SurveyAccessMapper;
import com.usiu.feedback.survey.mapper.SurveyMapper;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.*;
import static com.usiu.feedback.survey.SurveyFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SurveyAccessServiceTest {
    private SurveyRecipientRepository recipients;
    private SurveyRepository surveys;
    private RecipientTokenService tokens;
    private SurveyAccessService service;
    private Survey survey;
    private SurveyRecipient recipient;
    private String raw;

    @BeforeEach void setup() {
        recipients = mock(SurveyRecipientRepository.class);
        surveys = mock(SurveyRepository.class);
        tokens = new RecipientTokenService();
        service = new SurveyAccessService(recipients, surveys, tokens, new SurveyAccessMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
        raw = tokens.generate().rawToken();
        recipient = new SurveyRecipient();
        recipient.setId("recipient-1");
        recipient.setSurveyId("survey-1");
        recipient.setEmail("private@usiu.ac.ke");
        recipient.setTokenHash(tokens.hash(raw));
        recipient.setResponseStatus(ResponseStatus.PENDING);
        survey = new Survey();
        new SurveyMapper().apply(request(List.of(text(null))), survey);
        survey.setId("survey-1");
        survey.setStatus(SurveyStatus.ACTIVE);
        survey.setCreatedBy("private-creator");
        when(recipients.findByTokenHash(tokens.hash(raw))).thenReturn(Optional.of(recipient));
        when(surveys.findById("survey-1")).thenReturn(Optional.of(survey));
    }

    @Test void hashesTokenAndReturnsOnlyRequiredSurveyData() {
        var response = service.validate(raw);
        verify(recipients).findByTokenHash(tokens.hash(raw));
        verify(recipients, never()).findByTokenHash(raw);
        assertThat(response.surveyId()).isEqualTo("survey-1");
        assertThat(response.recipientId()).isEqualTo("recipient-1");
        assertThat(response.title()).isEqualTo(survey.getTitle());
        assertThat(response.description()).isEqualTo(survey.getDescription());
        assertThat(response.questions()).hasSize(1);
        assertThat(response.questions().getFirst().id()).isEqualTo(survey.getQuestions().getFirst().getId());
        assertThat(response.settings().anonymous()).isTrue();
        assertThat(response.settings().allowMultipleResponses()).isFalse();
        assertThat(response.settings().showThankYouMessage()).isTrue();
        assertThat(response.settings().thankYouMessage()).isEqualTo("Thank you");
        verify(recipients, never()).save(any(SurveyRecipient.class));
        verify(surveys, never()).save(any(Survey.class));
    }

    @Test void unknownTokenDoesNotLookUpSurvey() {
        assertThatThrownBy(() -> service.validate("unknown"))
                .isInstanceOf(SurveyAccessNotFoundException.class).hasMessage("Invalid survey access token");
        verifyNoInteractions(surveys);
    }

    @Test void nullAndBlankTokensAreRejectedWithoutDatabaseCalls() {
        assertThatThrownBy(() -> service.validate(null)).isInstanceOf(SurveyAccessNotFoundException.class);
        assertThatThrownBy(() -> service.validate(" ")).isInstanceOf(SurveyAccessNotFoundException.class);
        verifyNoInteractions(recipients, surveys);
    }

    @Test void tokenIsNotTrimmedOrChanged() {
        assertThatThrownBy(() -> service.validate(" " + raw)).isInstanceOf(SurveyAccessNotFoundException.class);
        verify(recipients).findByTokenHash(tokens.hash(" " + raw));
    }

    @Test void deletedSurveyMakesInvitationInvalid() {
        when(surveys.findById("survey-1")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.validate(raw)).isInstanceOf(SurveyAccessNotFoundException.class);
    }

    @ParameterizedTest
    @EnumSource(value = SurveyStatus.class, names = {"DRAFT", "SCHEDULED", "CLOSED", "ARCHIVED"})
    void rejectsEveryNonActiveStatus(SurveyStatus status) {
        survey.setStatus(status);
        assertThatThrownBy(() -> service.validate(raw)).isInstanceOf(SurveyUnavailableException.class);
    }

    @Test void rejectsFutureStartAndEndAtOrBeforeNow() {
        survey.setStartDate(NOW.plusSeconds(1));
        assertThatThrownBy(() -> service.validate(raw)).isInstanceOf(SurveyUnavailableException.class);
        survey.setStartDate(null);
        survey.setEndDate(NOW);
        assertThatThrownBy(() -> service.validate(raw)).isInstanceOf(SurveyUnavailableException.class);
        survey.setEndDate(NOW.minusSeconds(1));
        assertThatThrownBy(() -> service.validate(raw)).isInstanceOf(SurveyUnavailableException.class);
    }

    @Test void acceptsStartAtNowAndFutureEnd() {
        survey.setStartDate(NOW);
        survey.setEndDate(NOW.plusSeconds(1));
        assertThat(service.validate(raw).surveyId()).isEqualTo("survey-1");
    }

    @Test void rejectsCompletedSingleResponseRecipient() {
        recipient.setResponseStatus(ResponseStatus.COMPLETED);
        assertThatThrownBy(() -> service.validate(raw)).isInstanceOf(SurveyResponseCompletedException.class);
    }

    @Test void permitsCompletedRecipientWhenMultipleResponsesEnabled() {
        recipient.setResponseStatus(ResponseStatus.COMPLETED);
        survey.setSettings(new SurveySettings(true, true, true, "Thanks"));
        assertThat(service.validate(raw).settings().allowMultipleResponses()).isTrue();
    }

    @Test void unavailableSurveyTakesPrecedenceOverCompletedResponse() {
        survey.setStatus(SurveyStatus.CLOSED);
        recipient.setResponseStatus(ResponseStatus.COMPLETED);
        assertThatThrownBy(() -> service.validate(raw)).isInstanceOf(SurveyUnavailableException.class);
    }

    @Test void noSettingsDefaultsToSingleResponseAndNoOptionalDisplayFlags() {
        survey.setSettings(null);
        assertThat(service.validate(raw).settings().allowMultipleResponses()).isFalse();
        recipient.setResponseStatus(ResponseStatus.COMPLETED);
        assertThatThrownBy(() -> service.validate(raw)).isInstanceOf(SurveyResponseCompletedException.class);
    }

    @Test void revokedTokenHashIsNoLongerAccepted() {
        var old = raw;
        when(recipients.findByTokenHash(tokens.hash(old))).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.validate(old)).isInstanceOf(SurveyAccessNotFoundException.class);
    }
}
