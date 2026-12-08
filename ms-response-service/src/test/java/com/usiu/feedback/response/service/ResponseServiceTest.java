package com.usiu.feedback.response.service;

import java.time.Clock;
import java.time.ZoneOffset;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.DataAccessResourceFailureException;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.mapper.ResponseMapper;
import com.usiu.feedback.response.model.SurveyResponse;
import com.usiu.feedback.response.model.CompletionNotification;
import static com.usiu.feedback.response.ResponseFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResponseServiceTest {
    private static ValidatorFactory validators;
    private SurveyServiceClient client;
    private SubmissionStore store;
    private CompletionNotifier notifier;
    private ResponseService service;

    @BeforeAll static void validator() { validators = Validation.buildDefaultValidatorFactory(); }
    @AfterAll static void closeValidator() { validators.close(); }
    @BeforeEach void setup() {
        client = mock(SurveyServiceClient.class);
        store = mock(SubmissionStore.class);
        notifier = mock(CompletionNotifier.class);
        service = new ResponseService(client, new AnswerValidationService(), store, new ResponseMapper(), notifier,
                validators.getValidator(), Clock.fixed(NOW, ZoneOffset.UTC));
        when(client.validateToken("token")).thenReturn(survey(false));
        when(store.save(any(), any(), anyString(), any())).thenReturn(new CompletionNotification("notice", "hash"));
    }

    @Test void storesBeforeNotifyingAndReturnsMessage() {
        assertThat(service.submit("token", valid())).isEqualTo(new SubmissionResponse(true, "Thank you for your feedback."));
        var order = inOrder(store, notifier);
        order.verify(store).save(survey(false), valid(), "token", NOW);
        order.verify(notifier).attempt(new CompletionNotification("notice", "hash"));
    }

    @Test void publicSurveyOmitsRecipientIdentity() {
        var result = service.getSurvey("token");
        assertThat(result.surveyId()).isEqualTo("survey-1");
        assertThat(result.questions()).hasSize(6);
    }

    @Test void concurrentLedgerConflictReturns409AndDoesNotNotify() {
        when(store.save(any(), any(), anyString(), any())).thenThrow(new DuplicateKeyException("duplicate"));
        assertThatThrownBy(() -> service.submit("token", valid())).isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException)e).status()).isEqualTo(409));
        verifyNoInteractions(notifier);
    }

    @Test void invalidRequestNeverStoresOrNotifies() {
        assertThatThrownBy(() -> service.submit("token", new SubmissionRequest(null))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.submit("token", new SubmissionRequest(java.util.List.of()))).isInstanceOf(ApiException.class);
        verifyNoInteractions(store, notifier);
    }

    @Test void failedPersistenceDoesNotNotify() {
        when(store.save(any(), any(), anyString(), any())).thenThrow(new DataAccessResourceFailureException("offline"));
        assertThatThrownBy(() -> service.submit("token", valid())).isInstanceOf(DataAccessResourceFailureException.class);
        verifyNoInteractions(notifier);
    }
}
