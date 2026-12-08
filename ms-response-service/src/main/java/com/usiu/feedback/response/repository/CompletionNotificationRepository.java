package com.usiu.feedback.response.repository;

import java.util.List;
import org.springframework.data.mongodb.repository.MongoRepository;
import com.usiu.feedback.response.model.CompletionNotification;

public interface CompletionNotificationRepository extends MongoRepository<CompletionNotification, String> {
    List<CompletionNotification> findTop100ByOrderByIdAsc();
}
