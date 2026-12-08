package com.usiu.feedback.survey.service;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.mapper.SurveyRecipientMapper;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.*;

@Service
@RequiredArgsConstructor
public class SurveyRecipientService {
    private final SurveyRepository surveys;
    private final SurveyRecipientRepository recipients;
    private final RecipientTokenService tokens;
    private final RecipientCsvReader csv;
    private final SurveyRecipientMapper mapper;
    private final Validator validator;
    private final Clock clock;

    public RecipientImportResponse addManual(String surveyId, RecipientImportRequest request) {
        requireSurvey(surveyId);
        if (!validator.validate(request).isEmpty()) {
            throw new InvalidSurveyException("emails is required and must contain at most 10000 entries");
        }
        return addValidated(surveyId, request.emails());
    }

    public RecipientImportResponse addCsv(String surveyId, MultipartFile file) {
        requireSurvey(surveyId);
        return addValidated(surveyId, csv.read(file));
    }

    private void requireSurvey(String surveyId) {
        if (!surveys.existsById(surveyId)) throw new SurveyNotFoundException("Survey not found: " + surveyId);
    }

    private RecipientImportResponse addValidated(String surveyId, List<String> emails) {
        var unique = new LinkedHashSet<String>();
        int duplicates = 0;
        int blanks = 0;
        // Validate the whole input before writing any recipient.
        for (String email : emails) {
            if (email == null) throw new InvalidSurveyException("Email entries must be strings, not null");
            String normalized = email.strip().toLowerCase(Locale.ROOT);
            if (normalized.isEmpty()) { blanks++; continue; }
            if (!validator.validate(new EmailAddress(normalized)).isEmpty()) {
                throw new InvalidSurveyException("Invalid email address at entry " + (unique.size() + duplicates + blanks + 1));
            }
            if (!unique.add(normalized)) duplicates++;
        }
        var added = new ArrayList<SurveyRecipientResponse>();
        for (String email : unique) {
            if (recipients.existsBySurveyIdAndEmail(surveyId, email)) { duplicates++; continue; }
            var recipient = insert(surveyId, email);
            if (recipient == null) duplicates++;
            else added.add(mapper.toResponse(recipient));
        }
        return new RecipientImportResponse(added.size(), duplicates, blanks, List.copyOf(added));
    }

    private SurveyRecipient insert(String surveyId, String email) {
        for (int attempt = 0; attempt < 3; attempt++) {
            var token = tokens.generate();
            var recipient = new SurveyRecipient();
            recipient.setSurveyId(surveyId);
            recipient.setEmail(email);
            recipient.setTokenHash(token.tokenHash());
            recipient.setDeliveryStatus(DeliveryStatus.PENDING);
            recipient.setResponseStatus(ResponseStatus.PENDING);
            recipient.setCreatedAt(clock.instant());
            try {
                // insert rather than save: uniqueness must be enforced by MongoDB.
                return recipients.insert(recipient);
            } catch (DuplicateKeyException exception) {
                if (recipients.existsBySurveyIdAndEmail(surveyId, email)) return null;
                // A token-hash collision is retried with fresh cryptographic randomness.
            }
        }
        throw new SurveyConflictException("Unable to allocate a unique recipient token; retry the import");
    }

    private record EmailAddress(@NotBlank @Email @Size(max = 254) String value) {}
}
