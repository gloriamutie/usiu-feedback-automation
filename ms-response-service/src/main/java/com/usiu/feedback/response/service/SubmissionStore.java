package com.usiu.feedback.response.service;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.mapper.ResponseMapper;
import com.usiu.feedback.response.model.*;
import com.usiu.feedback.response.repository.*;

@Service
@RequiredArgsConstructor
public class SubmissionStore {
    private final MongoTemplate mongo;
    private final TransactionTemplate transactions;
    private final SubmissionFingerprintService fingerprints;
    private final SurveyResponseRepository responses;
    private final CompletionNotificationRepository notifications;
    private final ResponseMapper mapper;

    public CompletionNotification save(SurveyDefinition survey, SubmissionRequest request, String token, Instant now) {
        if (mongo.exists(Query.query(Criteria.where("completionPending").exists(true)), SurveyResponse.class)) {
            throw new ApiException(503, "Legacy responses must be migrated before accepting new submissions");
        }
        fingerprints.verifyKeyBinding();
        String fingerprint = fingerprints.fingerprint(survey.surveyId(), survey.recipientId());
        var notification = new CompletionNotification(UUID.randomUUID().toString(), fingerprints.tokenFingerprint(token));
        for (int attempt = 0; ; attempt++) {
            try {
                return transactions.execute(status -> {
                    // This ledger is keyed by stable invitation identity, not a rotating access token.
                    // All policies mark participation, preserving protection if multiple responses are later disabled.
                    if (survey.settings().allowMultipleResponses()) {
                        mongo.upsert(Query.query(Criteria.where("id").is(fingerprint)),
                                new Update().setOnInsert("surveyId", survey.surveyId()), SubmissionFingerprint.class);
                    } else {
                        mongo.insert(new SubmissionFingerprint(fingerprint, survey.surveyId()));
                    }
                    responses.insert(mapper.toEntity(survey, request, now));
                    notifications.insert(notification);
                    // A failed answer/outbox insert rolls back the ledger, so no invitation is lost.
                    return notification;
                });
            } catch (RuntimeException exception) {
                if (attempt >= 2 || !transientTransaction(exception)) throw exception;
            }
        }
    }

    private boolean transientTransaction(Throwable exception) {
        for (var cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof com.mongodb.MongoException mongoException
                    && mongoException.hasErrorLabel("TransientTransactionError")) return true;
        }
        return false;
    }
}
