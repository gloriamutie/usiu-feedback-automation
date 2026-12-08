package com.usiu.feedback.response.service;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;
import com.usiu.feedback.response.exception.ApiException;
import static com.usiu.feedback.response.ResponseFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class SurveyServiceClientTest {
    private MockRestServiceServer server;
    private SurveyServiceClient client;

    @BeforeEach void setup() {
        var builder = RestClient.builder().baseUrl("http://survey.test");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new SurveyServiceClient(builder.build());
    }
    @AfterEach void verifyServer() { server.verify(); }

    @Test void readsDefinitionAndCallsCompletionContract() {
        var body = JsonMapper.builder().build().writeValueAsString(survey(false));
        server.expect(requestTo("http://survey.test/internal/v1/survey-access/token"))
                .andExpect(method(HttpMethod.GET)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://survey.test/internal/v1/survey-access-fingerprints/fingerprint/completed"))
                .andExpect(method(HttpMethod.POST)).andRespond(withNoContent());
        assertThat(client.validateToken("token")).isEqualTo(survey(false));
        client.complete("fingerprint");
    }

    @ParameterizedTest @ValueSource(ints = {404, 409, 410, 500})
    void upstreamErrorsAreSanitizedAndAppropriateStatusesPreserved(int status) {
        server.expect(requestTo("http://survey.test/internal/v1/survey-access/secret-token"))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body("secret-token internal private error"));
        assertThatThrownBy(() -> client.validateToken("secret-token")).isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    assertThat(((ApiException)e).status()).isEqualTo(status == 500 ? 503 : status);
                    assertThat(e.getMessage()).doesNotContain("secret-token", "private error");
                });
    }

    @Test void rejectsEmptyDefinition() {
        server.expect(requestTo("http://survey.test/internal/v1/survey-access/token"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.validateToken("token")).isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException)e).status()).isEqualTo(502));
    }
    @Test void malformedUpstreamJsonReturns502WithoutLeakingPayload() {
        server.expect(requestTo("http://survey.test/internal/v1/survey-access/token"))
                .andRespond(withSuccess("{private-broken-json", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.validateToken("token")).isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    assertThat(((ApiException)e).status()).isEqualTo(502);
                    assertThat(e.getMessage()).doesNotContain("private-broken-json");
                });
    }

}
