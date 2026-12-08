package com.usiu.feedback.response.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.model.CompletionNotification;
import com.usiu.feedback.response.repository.CompletionNotificationRepository;

@Service
@Slf4j
@RequiredArgsConstructor
public class CompletionNotifier {
    private final SurveyServiceClient surveyClient;
    private final CompletionNotificationRepository repository;

    public void attempt(CompletionNotification notification) {
        try {
            surveyClient.complete(notification.tokenFingerprint());
            repository.deleteById(notification.id());
        } catch (ApiException | DataAccessException exception) {
            // Do not log exception text, fingerprints, recipient identity, or answer payloads.
            log.warn("Completion notification deferred; it remains queued for retry");
        }
    }
}
