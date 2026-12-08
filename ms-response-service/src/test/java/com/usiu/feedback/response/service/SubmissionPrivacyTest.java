package com.usiu.feedback.response.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import com.usiu.feedback.response.dto.SurveyDefinition;
import com.usiu.feedback.response.dto.SurveySettingsDto;
import com.usiu.feedback.response.mapper.ResponseMapper;
import com.usiu.feedback.response.exception.ApiException;
import static com.usiu.feedback.response.ResponseFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SubmissionPrivacyTest {
    @Test void anonymousMapperNeverRetainsRecipientIdentity() {
        var entity = new ResponseMapper().toEntity(survey(false), valid(), NOW);
        assertThat(entity.getRecipientId()).isNull();
        assertThat(entity.toString()).doesNotContain("recipient-1", "token", "email");
        assertThat(entity.getAnswers()).hasSize(6);
    }

    @Test void nonAnonymousSurveysStillSupportIdentity() {
        var original = survey(false);
        var identified = new SurveyDefinition(original.surveyId(), original.recipientId(), original.title(),
                original.description(), original.questions(), new SurveySettingsDto(false, false, false, null));
        assertThat(new ResponseMapper().toEntity(identified, valid(), NOW).getRecipientId()).isEqualTo("recipient-1");
    }

    @Test void fingerprintsAreKeyedStableScopedAndDoNotDependOnRotatingTokens() {
        var service = new SubmissionFingerprintService("test-only-random-secret-for-unit-test-32-bytes", mock(MongoTemplate.class));
        String key = service.fingerprint("survey-1", "recipient-1");
        assertThat(key).matches("[0-9a-f]{64}").doesNotContain("recipient-1", "survey-1");
        assertThat(key).isEqualTo(service.fingerprint("survey-1", "recipient-1"));
        assertThat(key).isNotEqualTo(service.fingerprint("survey-2", "recipient-1"));
        assertThat(key).isNotEqualTo(service.fingerprint("survey-1", "recipient-2"));
        assertThat(key).isNotEqualTo(service.tokenFingerprint("survey-1:recipient-1"));
        assertThat(service.tokenFingerprint("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test void missingSecretFailsClosedInsteadOfUsingAPublicOrRandomPerRestartKey() {
        var service = new SubmissionFingerprintService("", mock(MongoTemplate.class));
        assertThatThrownBy(() -> service.fingerprint("s", "r")).isInstanceOf(ApiException.class);
    }
}
