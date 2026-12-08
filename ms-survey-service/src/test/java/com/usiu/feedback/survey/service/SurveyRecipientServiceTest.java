package com.usiu.feedback.survey.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockMultipartFile;
import com.usiu.feedback.survey.dto.RecipientImportRequest;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.mapper.SurveyRecipientMapper;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.*;
import static com.usiu.feedback.survey.SurveyFixtures.NOW;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SurveyRecipientServiceTest {
    private static ValidatorFactory validators;
    private SurveyRepository surveys;
    private SurveyRecipientRepository repository;
    private RecipientTokenService tokens;
    private SurveyRecipientService service;

    @BeforeAll static void validators() { validators = Validation.buildDefaultValidatorFactory(); }
    @AfterAll static void closeValidators() { validators.close(); }

    @BeforeEach void setup() {
        surveys = mock(SurveyRepository.class);
        repository = mock(SurveyRecipientRepository.class);
        tokens = new RecipientTokenService();
        service = new SurveyRecipientService(surveys, repository, tokens, new RecipientCsvReader(),
                new SurveyRecipientMapper(), validators.getValidator(), Clock.fixed(NOW, ZoneOffset.UTC));
        when(surveys.existsById("survey-1")).thenReturn(true);
        when(repository.insert(any(SurveyRecipient.class))).thenAnswer(invocation -> {
            SurveyRecipient recipient = invocation.getArgument(0);
            recipient.setId("recipient-" + recipient.getEmail());
            return recipient;
        });
    }

    private MockMultipartFile csv(String contents) {
        return new MockMultipartFile("file", "recipients.csv", "text/csv", contents.getBytes(StandardCharsets.UTF_8));
    }

    @Test void manualCreatesSeparatePendingDocumentsWithHashesAndBackendTimestamp() {
        var result = service.addManual("survey-1", new RecipientImportRequest(List.of("Student1@usiu.ac.ke", " student2@usiu.ac.ke ")));
        assertThat(result.added()).isEqualTo(2);
        assertThat(result.duplicates()).isZero();
        assertThat(result.recipients()).extracting(r -> r.email()).containsExactly("student1@usiu.ac.ke", "student2@usiu.ac.ke");
        result.recipients().forEach(r -> {
            assertThat(r.surveyId()).isEqualTo("survey-1");
            assertThat(r.deliveryStatus()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(r.responseStatus()).isEqualTo(ResponseStatus.PENDING);
            assertThat(r.createdAt()).isEqualTo(NOW);
            assertThat(r.sentAt()).isNull();
            assertThat(r.respondedAt()).isNull();
        });
        var captured = ArgumentCaptor.forClass(SurveyRecipient.class);
        verify(repository, times(2)).insert(captured.capture());
        assertThat(captured.getAllValues()).extracting(SurveyRecipient::getTokenHash)
                .allMatch(hash -> hash.matches("[0-9a-f]{64}")).doesNotHaveDuplicates();
        verify(surveys, never()).save(any());
    }

    @Test void duplicatesAreRemovedWithinInputAndAgainstPersistedSurveyEmails() {
        when(repository.existsBySurveyIdAndEmail("survey-1", "existing@usiu.ac.ke")).thenReturn(true);
        var result = service.addManual("survey-1", new RecipientImportRequest(List.of(
                "new@usiu.ac.ke", " NEW@USIU.AC.KE ", "existing@usiu.ac.ke", "", "  ")));
        assertThat(result.added()).isEqualTo(1);
        assertThat(result.duplicates()).isEqualTo(2);
        assertThat(result.ignoredBlank()).isEqualTo(2);
        verify(repository, times(1)).insert(any(SurveyRecipient.class));
    }

    @Test void sameEmailMayBelongToDifferentSurveys() {
        when(surveys.existsById("survey-2")).thenReturn(true);
        service.addManual("survey-1", new RecipientImportRequest(List.of("same@usiu.ac.ke")));
        service.addManual("survey-2", new RecipientImportRequest(List.of("same@usiu.ac.ke")));
        var captured = ArgumentCaptor.forClass(SurveyRecipient.class);
        verify(repository, times(2)).insert(captured.capture());
        assertThat(captured.getAllValues()).extracting(SurveyRecipient::getSurveyId).containsExactly("survey-1", "survey-2");
        assertThat(captured.getAllValues()).extracting(SurveyRecipient::getTokenHash).doesNotHaveDuplicates();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-email", "student@", "@usiu.ac.ke", "student name@usiu.ac.ke", "a@b@c.com"})
    void malformedEmailRejectsWholeRequestBeforeWriting(String email) {
        assertThatThrownBy(() -> service.addManual("survey-1", new RecipientImportRequest(List.of("valid@usiu.ac.ke", email))))
                .isInstanceOf(InvalidSurveyException.class).hasMessageContaining("Invalid email");
        verify(repository, never()).insert(any(SurveyRecipient.class));
    }

    @Test void missingEmailListAndNullEntriesAreRejected() {
        assertThatThrownBy(() -> service.addManual("survey-1", new RecipientImportRequest(null)))
                .isInstanceOf(InvalidSurveyException.class);
        assertThatThrownBy(() -> service.addManual("survey-1", new RecipientImportRequest(java.util.Arrays.asList((String)null))))
                .isInstanceOf(InvalidSurveyException.class);
    }

    @Test void emptyAndBlankOnlyManualInputIsNoOp() {
        assertThat(service.addManual("survey-1", new RecipientImportRequest(List.of())).added()).isZero();
        var blank = service.addManual("survey-1", new RecipientImportRequest(List.of("", " ")));
        assertThat(blank.added()).isZero();
        assertThat(blank.ignoredBlank()).isEqualTo(2);
        verify(repository, never()).insert(any(SurveyRecipient.class));
    }

    @Test void importsCsvWithBomQuotedFieldsCrLfBlankRowsAndDuplicates() {
        var result = service.addCsv("survey-1", csv("\uFEFF\r\nemail\r\n\"student1@usiu.ac.ke\"\r\n\r\n  \r\n STUDENT1@USIU.AC.KE \r\nstudent2@usiu.ac.ke\r\n"));
        assertThat(result.added()).isEqualTo(2);
        assertThat(result.duplicates()).isEqualTo(1);
        assertThat(result.ignoredBlank()).isEqualTo(3);
    }

    @Test void csvChecksExistingRecipients() {
        when(repository.existsBySurveyIdAndEmail("survey-1", "existing@usiu.ac.ke")).thenReturn(true);
        var result = service.addCsv("survey-1", csv("email\nexisting@usiu.ac.ke\nnew@usiu.ac.ke\n"));
        assertThat(result.added()).isEqualTo(1);
        assertThat(result.duplicates()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\n\n", "name\nstudent@usiu.ac.ke", "email,name\na@usiu.ac.ke,A", "email\na@usiu.ac.ke,extra", "email\n\"unclosed", "email\nvalid@usiu.ac.ke\ninvalid"})
    void rejectsBadCsvWithoutInsertingAnyRows(String contents) {
        assertThatThrownBy(() -> service.addCsv("survey-1", csv(contents))).isInstanceOf(InvalidSurveyException.class);
        verify(repository, never()).insert(any(SurveyRecipient.class));
    }

    @Test void rejectsInvalidUtf8AndNullCsvFile() {
        var invalid = new MockMultipartFile("file", new byte[]{(byte)0xC3, (byte)0x28});
        assertThatThrownBy(() -> service.addCsv("survey-1", invalid)).isInstanceOf(InvalidSurveyException.class);
        assertThatThrownBy(() -> service.addCsv("survey-1", null)).isInstanceOf(InvalidSurveyException.class);
    }

    @Test void headerOnlyCsvIsNoOp() {
        assertThat(service.addCsv("survey-1", csv("email\n")).added()).isZero();
    }

    @Test void rejectsOversizedListsAndCsvRowCounts() {
        var emails = IntStream.range(0, 10001).mapToObj(i -> "student" + i + "@usiu.ac.ke").toList();
        assertThatThrownBy(() -> service.addManual("survey-1", new RecipientImportRequest(emails)))
                .isInstanceOf(InvalidSurveyException.class);
        assertThatThrownBy(() -> service.addCsv("survey-1", csv("email\n" + String.join("\n", emails))))
                .isInstanceOf(InvalidSurveyException.class);
        verify(repository, never()).insert(any(SurveyRecipient.class));
    }

    @Test void unknownSurveyIsRejectedBeforeImport() {
        assertThatThrownBy(() -> service.addManual("missing", new RecipientImportRequest(List.of("a@usiu.ac.ke"))))
                .isInstanceOf(SurveyNotFoundException.class);
        assertThatThrownBy(() -> service.addCsv("missing", csv("email\na@usiu.ac.ke")))
                .isInstanceOf(SurveyNotFoundException.class);
        verifyNoInteractions(repository);
    }

    @Test void concurrentDuplicateInsertIsCountedWithoutChangingExistingRecipient() {
        when(repository.existsBySurveyIdAndEmail("survey-1", "a@usiu.ac.ke")).thenReturn(false, true);
        when(repository.insert(any(SurveyRecipient.class))).thenThrow(new DuplicateKeyException("duplicate"));
        var result = service.addManual("survey-1", new RecipientImportRequest(List.of("a@usiu.ac.ke")));
        assertThat(result.added()).isZero();
        assertThat(result.duplicates()).isEqualTo(1);
        verify(repository, never()).save(any(SurveyRecipient.class));
    }

    @Test void tokenHashCollisionRetriesWithNewToken() {
        when(repository.insert(any(SurveyRecipient.class))).thenThrow(new DuplicateKeyException("hash collision"))
                .thenAnswer(invocation -> invocation.getArgument(0));
        assertThat(service.addManual("survey-1", new RecipientImportRequest(List.of("a@usiu.ac.ke"))).added()).isEqualTo(1);
        var captured = ArgumentCaptor.forClass(SurveyRecipient.class);
        verify(repository, times(2)).insert(captured.capture());
        assertThat(captured.getAllValues()).extracting(SurveyRecipient::getTokenHash).doesNotHaveDuplicates();
    }

    @Test void repeatedHashCollisionsReturnConflict() {
        when(repository.insert(any(SurveyRecipient.class))).thenThrow(new DuplicateKeyException("hash collision"));
        assertThatThrownBy(() -> service.addManual("survey-1", new RecipientImportRequest(List.of("a@usiu.ac.ke"))))
                .isInstanceOf(SurveyConflictException.class);
        verify(repository, times(3)).insert(any(SurveyRecipient.class));
    }
}
