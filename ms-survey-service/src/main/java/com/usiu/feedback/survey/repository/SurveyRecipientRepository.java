package com.usiu.feedback.survey.repository;

import java.util.List;
import java.util.Optional;
import com.usiu.feedback.survey.model.DeliveryStatus;
import org.springframework.data.mongodb.repository.MongoRepository;
import com.usiu.feedback.survey.model.SurveyRecipient;

public interface SurveyRecipientRepository extends MongoRepository<SurveyRecipient, String> {
    long countBySurveyId(String surveyId);
    long countBySurveyIdAndDeliveryStatus(String surveyId, DeliveryStatus status);
    long countBySurveyIdAndResponseStatus(String surveyId, com.usiu.feedback.survey.model.ResponseStatus status);
    List<SurveyRecipient> findBySurveyIdAndDeliveryStatus(String surveyId, DeliveryStatus deliveryStatus);
    Optional<SurveyRecipient> findByTokenHash(String tokenHash);
    boolean existsBySurveyIdAndEmail(String surveyId, String email);
}
