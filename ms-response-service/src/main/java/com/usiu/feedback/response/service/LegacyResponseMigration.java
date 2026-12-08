package com.usiu.feedback.response.service;

import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.ReplaceOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.model.SubmissionFingerprint;

@Service
@RequiredArgsConstructor
public class LegacyResponseMigration {
    private final MongoTemplate mongo;
    private final TransactionTemplate transactions;
    private final SubmissionFingerprintService fingerprints;
    private final SurveyServiceClient client;

    public long migrate(boolean apply) {
        var query = Query.query(Criteria.where("completionPending").exists(true));
        long count = mongo.count(query, "survey_responses");
        if (!apply || count == 0) return count;
        fingerprints.verifyKeyBinding();
        for (var legacy : mongo.find(query, Document.class, "survey_responses")) {
            String surveyId = legacy.getString("surveyId");
            String recipientId = legacy.getString("recipientId");
            if (surveyId == null || recipientId == null) {
                throw new ApiException(503, "Legacy response has no invitation identity; reconcile it before migration");
            }
            // Old outbox records have no recoverable token. Deliver their existing ID-based
            // callback before removing identity, rather than copying PII to the new queue.
            if (Boolean.TRUE.equals(legacy.getBoolean("completionPending"))) client.completeLegacyRecipient(recipientId);
            String fingerprint = fingerprints.fingerprint(surveyId, recipientId);
            transactions.executeWithoutResult(status -> {
                mongo.upsert(Query.query(Criteria.where("id").is(fingerprint)),
                        new Update().setOnInsert("surveyId", surveyId), SubmissionFingerprint.class);
                var replacement = new Document("_id", legacy.get("_id")).append("surveyId", surveyId)
                        .append("answers", legacy.get("answers")).append("submittedAt", legacy.get("submittedAt"));
                // An allow-list replacement strips every old identity/duplicate/outbox field.
                mongo.replace(Query.query(Criteria.where("_id").is(legacy.get("_id"))), replacement,
                        ReplaceOptions.none(), "survey_responses");
            });
        }
        return count;
    }
}
