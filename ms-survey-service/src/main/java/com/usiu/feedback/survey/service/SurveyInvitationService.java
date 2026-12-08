package com.usiu.feedback.survey.service;

import java.time.Clock;
import jakarta.mail.MessagingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import com.usiu.feedback.survey.config.InvitationProperties;
import com.usiu.feedback.survey.dto.InvitationSendResponse;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.*;

@Service
@Slf4j
@RequiredArgsConstructor
public class SurveyInvitationService {
    private final SurveyRepository surveys;
    private final SurveyRecipientRepository recipients;
    private final InvitationDeliveryRepository deliveries;
    private final RecipientTokenService tokens;
    private final InvitationEmailService email;
    private final InvitationProperties properties;
    private final Clock clock;

    public InvitationSendResponse send(String surveyId) {
        var survey = surveys.findById(surveyId)
                .orElseThrow(() -> new SurveyNotFoundException("Survey not found: " + surveyId));
        var now = clock.instant();
        if (survey.getStatus() != SurveyStatus.ACTIVE
                || (survey.getStartDate() != null && survey.getStartDate().isAfter(now))
                || (survey.getEndDate() != null && !survey.getEndDate().isAfter(now))) {
            throw new SurveyConflictException("Only active surveys within their configured dates may be sent");
        }
        String baseUrl = properties.validatedBaseUrl();
        int sent = 0;
        int failed = 0;
        int skipped = 0;
        for (var recipient : recipients.findBySurveyIdAndDeliveryStatus(surveyId, DeliveryStatus.PENDING)) {
            var token = claim(recipient);
            if (token == null) { skipped++; continue; }
            boolean delivered;
            try {
                email.send(survey, recipient.getEmail(), baseUrl + "/survey/" + token.rawToken());
                delivered = true;
            } catch (MailException | MessagingException exception) {
                // Log class names only: messages/stack traces can contain addresses, credentials or bearer URLs.
                Throwable cause = exception;
                for (int depth = 0; depth < 10 && cause.getCause() != null && cause.getCause() != cause; depth++) {
                    cause = cause.getCause();
                }
                log.warn("Invitation delivery failed: exceptionType={}, causeType={}",
                        exception.getClass().getSimpleName(), cause.getClass().getSimpleName());
                delivered = false;
            }
            // Storage failures are distinct from SMTP failures; never blindly resend an uncertain delivery.
            deliveries.complete(recipient.getId(), token.tokenHash(),
                    delivered ? DeliveryStatus.SENT : DeliveryStatus.FAILED, delivered ? clock.instant() : null);
            if (delivered) sent++;
            else failed++;
        }
        log.info("Invitation batch finished: sent={}, failed={}, skipped={}", sent, failed, skipped);
        return new InvitationSendResponse(sent, failed, skipped);
    }

    private RecipientTokenService.TokenMaterial claim(SurveyRecipient recipient) {
        for (int attempt = 0; attempt < 3; attempt++) {
            var token = tokens.generate();
            try {
                return deliveries.claim(recipient.getId(), recipient.getSurveyId(), token.tokenHash()) ? token : null;
            } catch (DuplicateKeyException exception) {
                // Extremely unlikely hash collision: retry before contacting SMTP.
            }
        }
        throw new SurveyConflictException("Unable to allocate a unique invitation token; retry sending");
    }
}
