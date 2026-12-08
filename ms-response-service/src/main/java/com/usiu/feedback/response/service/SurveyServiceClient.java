package com.usiu.feedback.response.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import com.usiu.feedback.response.dto.SurveyDefinition;
import com.usiu.feedback.response.exception.ApiException;

@Component
@RequiredArgsConstructor
public class SurveyServiceClient {
    private final RestClient surveyRestClient;

    public SurveyDefinition validateToken(String token) {
        try {
            var result = surveyRestClient.get().uri("/internal/v1/survey-access/{token}", token)
                    .retrieve().body(SurveyDefinition.class);
            if (result == null || result.surveyId() == null || result.recipientId() == null
                    || result.questions() == null || result.settings() == null) {
                throw new ApiException(502, "Survey service returned an invalid survey definition");
            }
            return result;
        } catch (RestClientResponseException exception) {
            throw upstream(exception);
        } catch (ResourceAccessException exception) {
            // Never propagate exception messages that can include bearer-token URLs.
            throw new ApiException(503, "Survey service is unavailable");
        } catch (RestClientException exception) {
            throw new ApiException(502, "Survey service returned an invalid survey definition");
        }
    }

    public void complete(String tokenFingerprint) {
        try {
            surveyRestClient.post().uri("/internal/v1/survey-access-fingerprints/{fingerprint}/completed", tokenFingerprint)
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException exception) {
            throw upstream(exception);
        } catch (RestClientException exception) {
            throw new ApiException(503, "Survey service is unavailable");
        }
    }

    public void completeLegacyRecipient(String recipientId) {
        try {
            surveyRestClient.post().uri("/internal/v1/recipients/{recipientId}/completed", recipientId)
                    .retrieve().toBodilessEntity();
        } catch (RestClientException exception) {
            throw new ApiException(503, "Legacy completion must succeed before privacy migration");
        }
    }

    private ApiException upstream(RestClientResponseException exception) {
        return switch (exception.getStatusCode().value()) {
            case 404 -> new ApiException(404, "Invalid survey invitation");
            case 410 -> new ApiException(410, "Survey is no longer available");
            case 409 -> new ApiException(409, "A response has already been completed for this invitation");
            default -> new ApiException(503, "Survey service is unavailable");
        };
    }
}
