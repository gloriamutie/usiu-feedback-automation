package com.usiu.feedback.survey.repository;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;
import com.usiu.feedback.survey.model.DeliveryStatus;
import com.usiu.feedback.survey.model.SurveyRecipient;

@Repository
@RequiredArgsConstructor
public class InvitationDeliveryRepository {
    private final MongoTemplate mongo;

    public boolean claim(String recipientId, String surveyId, String tokenHash) {
        var query = Query.query(Criteria.where("id").is(recipientId).and("surveyId").is(surveyId)
                .and("deliveryStatus").is(DeliveryStatus.PENDING).and("invitationInProgress").ne(true));
        var update = new Update().set("tokenHash", tokenHash).set("invitationInProgress", true);
        return mongo.updateFirst(query, update, SurveyRecipient.class).getModifiedCount() == 1;
    }

    public void complete(String recipientId, String tokenHash, DeliveryStatus status, Instant sentAt) {
        var query = Query.query(Criteria.where("id").is(recipientId).and("tokenHash").is(tokenHash)
                .and("deliveryStatus").is(DeliveryStatus.PENDING).and("invitationInProgress").is(true));
        var update = new Update().set("deliveryStatus", status).set("sentAt", sentAt).unset("invitationInProgress");
        if (mongo.updateFirst(query, update, SurveyRecipient.class).getModifiedCount() != 1) {
            throw new IllegalStateException("Recipient delivery result could not be persisted");
        }
    }
}
