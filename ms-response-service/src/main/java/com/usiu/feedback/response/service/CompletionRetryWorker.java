package com.usiu.feedback.response.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.usiu.feedback.response.repository.CompletionNotificationRepository;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "feedback.completion-retry-enabled", havingValue = "true", matchIfMissing = true)
public class CompletionRetryWorker {
    private final CompletionNotificationRepository repository;
    private final CompletionNotifier notifier;

    @Scheduled(fixedDelayString = "${feedback.completion-retry-delay:30000}", initialDelayString = "${feedback.completion-retry-delay:30000}")
    public void retry() {
        repository.findTop100ByOrderByIdAsc().forEach(notifier::attempt);
    }
}
