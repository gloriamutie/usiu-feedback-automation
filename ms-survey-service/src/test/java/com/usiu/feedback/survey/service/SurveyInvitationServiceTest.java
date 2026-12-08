package com.usiu.feedback.survey.service;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Pattern;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import com.usiu.feedback.survey.config.InvitationProperties;
import com.usiu.feedback.survey.dto.InvitationSendResponse;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.*;
import static com.usiu.feedback.survey.SurveyFixtures.NOW;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SurveyInvitationServiceTest {
    private SurveyRepository surveys;
    private SurveyRecipientRepository recipients;
    private InvitationDeliveryRepository deliveries;
    private JavaMailSender sender;
    private SurveyInvitationService service;
    private Survey survey;
    private final RecipientTokenService tokens = new RecipientTokenService();

    @BeforeEach void setup() throws Exception {
        surveys = mock(SurveyRepository.class);
        recipients = mock(SurveyRecipientRepository.class);
        deliveries = mock(InvitationDeliveryRepository.class);
        sender = mock(JavaMailSender.class);
        when(sender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        survey = new Survey();
        survey.setId("survey-1");
        survey.setStatus(SurveyStatus.ACTIVE);
        survey.setTitle("Course & feedback");
        survey.setDescription("Tell us <script>alert(1)</script> about your course.");
        when(surveys.findById("survey-1")).thenReturn(Optional.of(survey));
        when(deliveries.claim(anyString(), anyString(), anyString())).thenReturn(true);
        when(recipients.findBySurveyIdAndDeliveryStatus("survey-1", DeliveryStatus.PENDING))
                .thenReturn(List.of(recipient("r1", "student1@usiu.ac.ke"), recipient("r2", "student2@usiu.ac.ke")));
        service = create(new InvitationProperties("feedback@usiu.ac.ke", "http://localhost:3000/"));
    }

    private SurveyInvitationService create(InvitationProperties properties) throws Exception {
        return new SurveyInvitationService(surveys, recipients, deliveries, tokens,
                new InvitationEmailService(sender, properties), properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private SurveyRecipient recipient(String id, String address) {
        var recipient = new SurveyRecipient();
        recipient.setId(id);
        recipient.setSurveyId("survey-1");
        recipient.setEmail(address);
        recipient.setTokenHash("old-import-hash");
        recipient.setDeliveryStatus(DeliveryStatus.PENDING);
        return recipient;
    }

    @Test void sendsHtmlWithFreshTokensPersistsHashesBeforeSendingAndMarksSent() throws Exception {
        assertThat(service.send("survey-1")).isEqualTo(new InvitationSendResponse(2, 0, 0));
        var messages = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender, times(2)).send(messages.capture());
        for (int i = 0; i < 2; i++) {
            var message = messages.getAllValues().get(i);
            message.saveChanges();
            assertThat(message.isMimeType("text/html")).isTrue();
            assertThat(message.getSubject()).isEqualTo("USIU-Africa Feedback Survey: Course & feedback");
            assertThat(message.getFrom()[0].toString()).isEqualTo("feedback@usiu.ac.ke");
            assertThat(message.getAllRecipients()).hasSize(1);
            assertThat(message.getAllRecipients()[0].toString()).isEqualTo("student" + (i + 1) + "@usiu.ac.ke");
            String html = (String) message.getContent();
            assertThat(html).contains("Hello,", "Complete Survey", "Course &amp; feedback", "&lt;script&gt;", "Thank you for sharing your feedback.")
                    .doesNotContain("<script>", "old-import-hash", "tokenHash");
            var match = Pattern.compile("http://localhost:3000/survey/([A-Za-z0-9_-]{43})").matcher(html);
            assertThat(match.find()).isTrue();
            String hash = tokens.hash(match.group(1));
            verify(deliveries).claim("r" + (i + 1), "survey-1", hash);
            verify(deliveries).complete("r" + (i + 1), hash, DeliveryStatus.SENT, NOW);
        }
        var order = inOrder(deliveries, sender);
        order.verify(deliveries).claim(eq("r1"), eq("survey-1"), anyString());
        order.verify(sender).createMimeMessage();
        order.verify(sender).send(any(MimeMessage.class));
        order.verify(deliveries).complete(eq("r1"), anyString(), eq(DeliveryStatus.SENT), eq(NOW));
        verify(recipients).findBySurveyIdAndDeliveryStatus("survey-1", DeliveryStatus.PENDING);
    }

    @Test void failedSendMarksFailedWithNoSentAtAndContinues() {
        doThrow(new MailSendException("SMTP unavailable")).doNothing().when(sender).send(any(MimeMessage.class));
        assertThat(service.send("survey-1")).isEqualTo(new InvitationSendResponse(1, 1, 0));
        verify(deliveries).complete(eq("r1"), anyString(), eq(DeliveryStatus.FAILED), isNull());
        verify(deliveries).complete(eq("r2"), anyString(), eq(DeliveryStatus.SENT), eq(NOW));
        verify(sender, times(2)).send(any(MimeMessage.class));
    }

    @Test void messagePreparationFailureAlsoContinues() {
        when(recipients.findBySurveyIdAndDeliveryStatus("survey-1", DeliveryStatus.PENDING))
                .thenReturn(List.of(recipient("r1", "invalid@"), recipient("r2", "student2@usiu.ac.ke")));
        assertThat(service.send("survey-1")).isEqualTo(new InvitationSendResponse(1, 1, 0));
        verify(deliveries).complete(eq("r1"), anyString(), eq(DeliveryStatus.FAILED), isNull());
        verify(sender, times(1)).send(any(MimeMessage.class));
    }

    @ParameterizedTest
    @EnumSource(value = SurveyStatus.class, names = {"DRAFT", "SCHEDULED", "CLOSED", "ARCHIVED"})
    void nonActiveSurveysCannotBeSent(SurveyStatus status) {
        survey.setStatus(status);
        assertThatThrownBy(() -> service.send("survey-1")).isInstanceOf(SurveyConflictException.class);
        verifyNoInteractions(sender, recipients, deliveries);
    }

    @Test void enforcesDateWindowEvenIfStatusIsActive() {
        survey.setStartDate(NOW.plusSeconds(1));
        assertThatThrownBy(() -> service.send("survey-1")).isInstanceOf(SurveyConflictException.class);
        survey.setStartDate(null);
        survey.setEndDate(NOW);
        assertThatThrownBy(() -> service.send("survey-1")).isInstanceOf(SurveyConflictException.class);
        verifyNoInteractions(sender);
    }

    @Test void missingSurveyReturnsNotFound() {
        assertThatThrownBy(() -> service.send("missing")).isInstanceOf(SurveyNotFoundException.class);
        verifyNoInteractions(sender, recipients, deliveries);
    }

    @Test void noPendingRecipientsIsNoOp() {
        when(recipients.findBySurveyIdAndDeliveryStatus("survey-1", DeliveryStatus.PENDING)).thenReturn(List.of());
        assertThat(service.send("survey-1")).isEqualTo(new InvitationSendResponse(0, 0, 0));
        verifyNoInteractions(sender, deliveries);
    }

    @Test void concurrentClaimLoserDoesNotSendOrRotateWinnerToken() {
        when(deliveries.claim(eq("r1"), anyString(), anyString())).thenReturn(false);
        assertThat(service.send("survey-1")).isEqualTo(new InvitationSendResponse(1, 0, 1));
        verify(deliveries, never()).complete(eq("r1"), anyString(), any(), any());
        verify(sender, times(1)).send(any(MimeMessage.class));
    }

    @Test void retriesHashCollisionBeforeSending() {
        when(deliveries.claim(eq("r1"), anyString(), anyString()))
                .thenThrow(new DuplicateKeyException("collision")).thenReturn(true);
        assertThat(service.send("survey-1").sent()).isEqualTo(2);
        verify(deliveries, times(2)).claim(eq("r1"), anyString(), anyString());
    }

    @Test void persistenceFailureBeforeSendDoesNotSendAnyEmail() {
        when(deliveries.claim(anyString(), anyString(), anyString())).thenThrow(new IllegalStateException("database unavailable"));
        assertThatThrownBy(() -> service.send("survey-1")).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(sender);
    }

    @Test void deliveryResultStorageFailureDoesNotMarkSuccessfulMailFailedOrResend() {
        doThrow(new IllegalStateException("database unavailable")).when(deliveries)
                .complete(eq("r1"), anyString(), eq(DeliveryStatus.SENT), any());
        assertThatThrownBy(() -> service.send("survey-1")).isInstanceOf(IllegalStateException.class);
        verify(sender, times(1)).send(any(MimeMessage.class));
        verify(deliveries, never()).complete(anyString(), anyString(), eq(DeliveryStatus.FAILED), any());
    }

    @Test void configurationIsValidatedBeforeClaimingRecipients() throws Exception {
        for (var settings : List.of(new InvitationProperties("", "http://localhost:3000"),
                new InvitationProperties("bad@", "http://localhost:3000"),
                new InvitationProperties("a@usiu.ac.ke", "javascript:alert(1)"),
                new InvitationProperties("a@usiu.ac.ke", "https://example.com?token=x"))) {
            var invalid = create(settings);
            assertThatThrownBy(() -> invalid.send("survey-1")).isInstanceOf(InvitationConfigurationException.class);
        }
        verifyNoInteractions(sender, recipients, deliveries);
    }

    @Test void supportsHttpsBaseUrlAndNullDescriptionWithoutHeaderInjection() throws Exception {
        survey.setDescription(null);
        survey.setTitle("Title\r\nInjected: header");
        var configured = create(new InvitationProperties("feedback@usiu.ac.ke", "https://feedback.usiu.ac.ke"));
        configured.send("survey-1");
        var message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender, times(2)).send(message.capture());
        assertThat(message.getValue().getSubject()).doesNotContain("\r", "\n");
        assertThat((String) message.getValue().getContent()).contains("https://feedback.usiu.ac.ke/survey/").doesNotContain(">null<");
    }
}
