package com.usiu.feedback.survey.service;

import java.util.Base64;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class RecipientTokenServiceTest {
    private final RecipientTokenService service = new RecipientTokenService();

    @Test void generatesIndependentUrlSafe256BitTokensAndSha256Hashes() {
        var rawTokens = new HashSet<String>();
        var hashes = new HashSet<String>();
        for (int i = 0; i < 1000; i++) {
            var token = service.generate();
            assertThat(token.rawToken()).matches("[A-Za-z0-9_-]{43}");
            assertThat(Base64.getUrlDecoder().decode(token.rawToken())).hasSize(32);
            assertThat(token.tokenHash()).matches("[0-9a-f]{64}");
            assertThat(token.tokenHash()).isEqualTo(service.hash(token.rawToken())).isNotEqualTo(token.rawToken());
            assertThat(token.toString()).doesNotContain(token.rawToken(), token.tokenHash());
            assertThat(rawTokens.add(token.rawToken())).isTrue();
            assertThat(hashes.add(token.tokenHash())).isTrue();
        }
    }

    @Test void sha256MatchesKnownVectorAndIsDeterministic() {
        assertThat(service.hash("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(service.hash("abc")).isEqualTo(service.hash("abc"));
        assertThat(service.hash("abc")).isNotEqualTo(service.hash("abd"));
    }
}
