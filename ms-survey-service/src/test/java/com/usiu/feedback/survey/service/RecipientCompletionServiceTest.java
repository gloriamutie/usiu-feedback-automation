package com.usiu.feedback.survey.service;

import java.time.Clock;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.UpdateDefinition;
import com.usiu.feedback.survey.exception.SurveyNotFoundException;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.SurveyRecipientRepository;
import static com.usiu.feedback.survey.SurveyFixtures.NOW;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecipientCompletionServiceTest {
    private final SurveyRecipientRepository repository = mock(SurveyRecipientRepository.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final RecipientCompletionService service = new RecipientCompletionService(repository, mongo, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test void atomicallyCompletesOnlyUncompletedRecipientWithBackendTimestamp() {
        when(repository.existsById("r1")).thenReturn(true);
        service.complete("r1");
        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(UpdateDefinition.class);
        verify(mongo).updateFirst(query.capture(), update.capture(), eq(SurveyRecipient.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("id", "r1");
        assertThat(query.getValue().getQueryObject().get("responseStatus").toString()).contains("$ne", "COMPLETED");
        assertThat((org.bson.Document)update.getValue().getUpdateObject().get("$set"))
                .containsEntry("responseStatus", ResponseStatus.COMPLETED).containsEntry("respondedAt", NOW);
    }

    @Test void missingRecipientReturns404WithoutUpdating() {
        assertThatThrownBy(() -> service.complete("missing")).isInstanceOf(SurveyNotFoundException.class);
        verifyNoInteractions(mongo);
    }
    @Test void fingerprintCompletionLooksUpRecipientOnlyInsideSurveyService() {
        var recipient = new SurveyRecipient(); recipient.setId("r1");
        String hash = "a".repeat(64);
        when(repository.findByTokenHash(hash)).thenReturn(java.util.Optional.of(recipient));
        when(repository.existsById("r1")).thenReturn(true);
        service.completeFingerprint(hash);
        verify(repository).findByTokenHash(hash);
        verify(mongo).updateFirst(any(Query.class), any(UpdateDefinition.class), eq(SurveyRecipient.class));
    }

    @Test void invalidFingerprintDoesNotPerformDatabaseQueries() {
        assertThatThrownBy(() -> service.completeFingerprint("raw-token")).isInstanceOf(SurveyNotFoundException.class);
        verifyNoInteractions(repository, mongo);
    }

}
