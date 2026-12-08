package com.usiu.feedback.survey.repository;

import com.mongodb.client.result.UpdateResult;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.UpdateDefinition;
import com.usiu.feedback.survey.model.*;
import static com.usiu.feedback.survey.SurveyFixtures.NOW;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class InvitationDeliveryRepositoryTest {
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final InvitationDeliveryRepository repository = new InvitationDeliveryRepository(mongo);

    @Test void atomicallyClaimsOnlyPendingUnclaimedRecipientAndPersistsOnlyHash() {
        when(mongo.updateFirst(any(Query.class), any(UpdateDefinition.class), eq(SurveyRecipient.class)))
                .thenReturn(UpdateResult.acknowledged(1, 1L, null));
        assertThat(repository.claim("r1", "s1", "hash")).isTrue();
        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(UpdateDefinition.class);
        verify(mongo).updateFirst(query.capture(), update.capture(), eq(SurveyRecipient.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("id", "r1").containsEntry("surveyId", "s1")
                .containsEntry("deliveryStatus", DeliveryStatus.PENDING);
        assertThat(query.getValue().getQueryObject().get("invitationInProgress").toString()).contains("$ne", "true");
        assertThat(update.getValue().getUpdateObject().toJson()).contains("tokenHash", "invitationInProgress").doesNotContain("rawToken");
    }

    @Test void concurrentClaimReturnsFalse() {
        when(mongo.updateFirst(any(Query.class), any(UpdateDefinition.class), eq(SurveyRecipient.class)))
                .thenReturn(UpdateResult.acknowledged(0, 0L, null));
        assertThat(repository.claim("r1", "s1", "hash")).isFalse();
    }

    @Test void completesOnlyOwnClaimAndClearsIt() {
        when(mongo.updateFirst(any(Query.class), any(UpdateDefinition.class), eq(SurveyRecipient.class)))
                .thenReturn(UpdateResult.acknowledged(1, 1L, null));
        repository.complete("r1", "hash", DeliveryStatus.SENT, NOW);
        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(UpdateDefinition.class);
        verify(mongo).updateFirst(query.capture(), update.capture(), eq(SurveyRecipient.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("tokenHash", "hash").containsEntry("invitationInProgress", true);
        var fields = (org.bson.Document) update.getValue().getUpdateObject().get("$set");
        assertThat(fields).containsEntry("deliveryStatus", DeliveryStatus.SENT).containsEntry("sentAt", NOW);
        assertThat(update.getValue().getUpdateObject()).containsKey("$unset");
    }

    @Test void lostClaimCannotReportSuccess() {
        when(mongo.updateFirst(any(Query.class), any(UpdateDefinition.class), eq(SurveyRecipient.class)))
                .thenReturn(UpdateResult.acknowledged(0, 0L, null));
        assertThatThrownBy(() -> repository.complete("r1", "hash", DeliveryStatus.SENT, NOW))
                .isInstanceOf(IllegalStateException.class);
    }
}
