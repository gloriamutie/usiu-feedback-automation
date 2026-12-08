package com.usiu.feedback.survey.repository;

import org.springframework.data.mongodb.repository.MongoRepository;
import com.usiu.feedback.survey.model.Survey;

public interface SurveyRepository extends MongoRepository<Survey, String> {}
