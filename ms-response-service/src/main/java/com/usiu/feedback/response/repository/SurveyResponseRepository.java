package com.usiu.feedback.response.repository;

import org.springframework.data.mongodb.repository.MongoRepository;
import com.usiu.feedback.response.model.SurveyResponse;

public interface SurveyResponseRepository extends MongoRepository<SurveyResponse, String> {}
