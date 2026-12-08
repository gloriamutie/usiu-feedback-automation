package com.usiu.feedback.response.service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import com.usiu.feedback.response.dto.SurveyReportMetadata;
import com.usiu.feedback.response.exception.ApiException;
@Component
@RequiredArgsConstructor
public class ReportSurveyClient {
    private final RestClient surveyRestClient;
    public SurveyReportMetadata get(String surveyId) {
        try {
            var result = surveyRestClient.get().uri("/internal/v1/surveys/{surveyId}/report-metadata", surveyId)
                    .retrieve().body(SurveyReportMetadata.class);
            if (result == null || !surveyId.equals(result.surveyId()) || result.questions() == null
                    || result.settings() == null) throw new ApiException(502, "Invalid survey reporting metadata");
            return result;
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) throw new ApiException(404, "Survey not found");
            throw new ApiException(503, "Survey service is unavailable");
        } catch (ResourceAccessException e) {
            throw new ApiException(503, "Survey service is unavailable");
        } catch (RestClientException e) {
            throw new ApiException(502, "Invalid survey reporting metadata");
        }
    }
}
