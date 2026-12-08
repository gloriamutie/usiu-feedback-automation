package com.usiu.feedback.response.service;

import java.util.List;
import org.junit.jupiter.api.Test;
import com.usiu.feedback.response.exception.ApiException;
import com.usiu.feedback.response.model.CompletionNotification;
import com.usiu.feedback.response.repository.CompletionNotificationRepository;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class CompletionNotifierTest {
    @Test void retriesFailedNotificationWithoutPersistingAnotherResponse() {
        var client = mock(SurveyServiceClient.class);
        var repository = mock(CompletionNotificationRepository.class);
        var notifier = new CompletionNotifier(client, repository);
        var response = new CompletionNotification("id", "hash");
        doThrow(new ApiException(503, "offline")).doNothing().when(client).complete("hash");
        notifier.attempt(response);
        verify(repository, never()).deleteById(anyString());
        when(repository.findTop100ByOrderByIdAsc()).thenReturn(List.of(response));
        new CompletionRetryWorker(repository, notifier).retry();
        verify(repository).deleteById("id");
        verify(client, times(2)).complete("hash");
        verify(repository, never()).insert(any(CompletionNotification.class));
    }
}
