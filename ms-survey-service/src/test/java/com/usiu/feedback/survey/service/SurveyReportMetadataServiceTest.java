package com.usiu.feedback.survey.service;
import org.junit.jupiter.api.Test;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.SurveyRecipientRepository;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class SurveyReportMetadataServiceTest {
    @Test void metadataContainsCountsWithoutRecipientsOrTokens() {
        var surveys = mock(SurveyService.class);
        var recipients = mock(SurveyRecipientRepository.class);
        when(surveys.findById("s")).thenReturn(new SurveyResponse("s", "Title", null, "ICT", SurveyStatus.CLOSED,
                java.util.List.of(), new SurveySettingsDto(true, false, true, "Thanks"), null, null,
                "creator", null, null, AudienceSelection.TARGETED, TargetSource.MANUAL));
        when(recipients.countBySurveyId("s")).thenReturn(10L);
        when(recipients.countBySurveyIdAndDeliveryStatus("s", DeliveryStatus.SENT)).thenReturn(8L);
        when(recipients.countBySurveyIdAndResponseStatus("s", ResponseStatus.COMPLETED)).thenReturn(6L);
        var result = new SurveyReportMetadataService(surveys, recipients).get("s");
        assertThat(result.totalRecipients()).isEqualTo(10);
        assertThat(result.completedInvitations()).isEqualTo(6);
        assertThat(result.status()).isEqualTo("CLOSED");
        assertThat(java.util.Arrays.stream(result.getClass().getRecordComponents()).map(c -> c.getName()))
                .doesNotContain("email", "recipientId", "tokenHash", "createdBy");
    }
}
