package com.usiu.feedback.response.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.model.FingerprintKeyBinding;

@Service
public class SubmissionFingerprintService {
    private final String secret;
    private final MongoTemplate mongo;

    public SubmissionFingerprintService(@Value("${feedback.submission-fingerprint-secret:}") String secret, MongoTemplate mongo) {
        this.secret = secret;
        this.mongo = mongo;
    }

    public String fingerprint(String surveyId, String recipientId) {
        return hmac(surveyId.length() + ":" + surveyId + ":" + recipientId);
    }

    private String hmac(String input) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new ApiException(503, "Configure a stable SUBMISSION_FINGERPRINT_SECRET of at least 32 random bytes");
        }
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA-256 is unavailable", exception);
        }
    }

    public void verifyKeyBinding() {
        String check = hmac("feedback-submission-fingerprint-key-v1");
        // Fail closed on accidental key rotation: otherwise old duplicate markers become invisible.
        mongo.upsert(Query.query(Criteria.where("id").is("submission-key")),
                new Update().setOnInsert("keyCheck", check), FingerprintKeyBinding.class);
        var binding = mongo.findById("submission-key", FingerprintKeyBinding.class);
        if (binding == null || !MessageDigest.isEqual(check.getBytes(StandardCharsets.UTF_8), binding.keyCheck().getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(503, "Submission fingerprint key differs from this database's configured key");
        }
    }

    public String tokenFingerprint(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) { throw new IllegalStateException("SHA-256 is unavailable", exception); }
    }
}
