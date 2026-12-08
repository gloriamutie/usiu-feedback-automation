package com.usiu.feedback.survey.service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.usiu.feedback.survey.dto.SurveyReportMetadata;
import com.usiu.feedback.survey.repository.SurveyRecipientRepository;
import com.usiu.feedback.survey.model.DeliveryStatus;
import com.usiu.feedback.survey.model.ResponseStatus;
@Service
@RequiredArgsConstructor
public class SurveyReportMetadataService {
    private final SurveyService surveys;
    private final SurveyRecipientRepository recipients;
    public SurveyReportMetadata get(String surveyId) {
        var survey = surveys.findById(surveyId);
        return new SurveyReportMetadata(survey.id(), survey.title(), survey.description(), survey.department(),
                survey.status().name(), survey.startDate(), survey.endDate(), survey.settings(), survey.questions(),
                recipients.countBySurveyId(surveyId),
                recipients.countBySurveyIdAndDeliveryStatus(surveyId, DeliveryStatus.SENT),
                recipients.countBySurveyIdAndDeliveryStatus(surveyId, DeliveryStatus.FAILED),
                recipients.countBySurveyIdAndDeliveryStatus(surveyId, DeliveryStatus.PENDING),
                recipients.countBySurveyIdAndResponseStatus(surveyId, ResponseStatus.COMPLETED));
    }
}
