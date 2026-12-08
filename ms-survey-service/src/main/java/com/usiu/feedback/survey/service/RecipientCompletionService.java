package com.usiu.feedback.survey.service;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import com.usiu.feedback.survey.exception.SurveyNotFoundException;
import com.usiu.feedback.survey.model.ResponseStatus;
import com.usiu.feedback.survey.model.SurveyRecipient;
import com.usiu.feedback.survey.repository.SurveyRecipientRepository;

@Service
@RequiredArgsConstructor
public class RecipientCompletionService {
    private final SurveyRecipientRepository recipients;
    private final MongoTemplate mongo;
    private final Clock clock;

    public void completeFingerprint(String fingerprint) {
        if (fingerprint == null || !fingerprint.matches("[0-9a-f]{64}")) throw new SurveyNotFoundException("Invalid invitation fingerprint");
        var recipient = recipients.findByTokenHash(fingerprint)
                .orElseThrow(() -> new SurveyNotFoundException("Invalid invitation fingerprint"));
        complete(recipient.getId());
    }

    public void complete(String recipientId) {
        if (!recipients.existsById(recipientId)) throw new SurveyNotFoundException("Recipient not found");
        var query = Query.query(Criteria.where("id").is(recipientId).and("responseStatus").ne(ResponseStatus.COMPLETED));
        // First completion wins; retries never overwrite the original response timestamp.
        mongo.updateFirst(query, new Update().set("responseStatus", ResponseStatus.COMPLETED)
                .set("respondedAt", clock.instant()), SurveyRecipient.class);
    }
}
