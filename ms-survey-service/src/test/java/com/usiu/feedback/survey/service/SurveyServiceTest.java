package com.usiu.feedback.survey.service;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.mapper.SurveyMapper;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.SurveyRepository;
import static com.usiu.feedback.survey.SurveyFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SurveyServiceTest {
    private static ValidatorFactory validators;
    private SurveyRepository repository;
    private SurveyService service;
    private Survey survey;

    @BeforeAll static void validators() { validators = Validation.buildDefaultValidatorFactory(); }
    @AfterAll static void closeValidators() { validators.close(); }

    @BeforeEach void setup() {
        repository = mock(SurveyRepository.class);
        service = new SurveyService(repository, new SurveyMapper(), validators.getValidator(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.save(any(Survey.class))).thenAnswer(invocation -> {
            Survey saved = invocation.getArgument(0);
            saved.setId("survey-1");
            survey = saved;
            return saved;
        });
        when(repository.findById(anyString())).thenAnswer(invocation -> Optional.ofNullable(survey));
    }

    @Test void createsDraftWithBackendIdsAndTimestampsAndEmbeddedSettings() {
        var response = service.create(request(List.of(text(null), text(null))));
        assertThat(response.status()).isEqualTo(SurveyStatus.DRAFT);
        assertThat(response.createdAt()).isEqualTo(NOW);
        assertThat(response.updatedAt()).isEqualTo(NOW);
        assertThat(response.createdBy()).isEqualTo("lecturer");
        assertThat(response.settings().anonymous()).isTrue();
        assertThat(response.questions()).hasSize(2);
        response.questions().forEach(q -> assertThat(UUID.fromString(q.id()).toString()).isEqualTo(q.id()));
        assertThat(response.questions().get(0).id()).isNotEqualTo(response.questions().get(1).id());
    }

    @Test void draftMayHaveNoQuestionsButCannotPublish() {
        var result = service.create(request(null));
        assertThat(result.questions()).isEmpty();
        assertThatThrownBy(() -> service.publish(result.id())).isInstanceOf(InvalidSurveyException.class);
    }

    @Test void rejectsBlankTitle() {
        var r = request(List.of());
        var invalid = new SurveyRequest(" ", null, null, r.questions(), null, null, null, null, null, null);
        assertThatThrownBy(() -> service.create(invalid)).isInstanceOf(InvalidSurveyException.class);
        verify(repository, never()).save(any());
    }

    @Test void rejectsReversedDates() {
        assertThatThrownBy(() -> service.create(dates(NOW.plusSeconds(1), NOW)))
                .isInstanceOf(InvalidSurveyException.class).hasMessageContaining("startDate");
    }

    @ParameterizedTest
    @EnumSource(value = QuestionType.class, names = {"SINGLE_CHOICE", "MULTIPLE_CHOICE"})
    void choiceRequiresOptions(QuestionType type) {
        var q = new QuestionRequest(null, "Choose", type, true, 1, List.of(), null, null);
        assertThatThrownBy(() -> service.create(request(List.of(q))))
                .isInstanceOf(InvalidSurveyException.class).hasMessageContaining("options");
    }

    @ParameterizedTest
    @EnumSource(QuestionType.class)
    void acceptsEverySupportedQuestionType(QuestionType type) {
        var q = new QuestionRequest(null, "Question", type, false, 0, List.of("A", "B"), 1, 5);
        assertThat(service.create(request(List.of(q))).questions().getFirst().type()).isEqualTo(type);
    }

    @Test void ratingRequiresBothBoundsAndIncreasingRange() {
        for (Integer[] bounds : List.of(new Integer[]{null, 5}, new Integer[]{1, null},
                new Integer[]{5, 1}, new Integer[]{1, 1})) {
            var q = new QuestionRequest(null, "Rate", QuestionType.RATING, true, 1, null, bounds[0], bounds[1]);
            assertThatThrownBy(() -> service.create(request(List.of(q))))
                    .isInstanceOf(InvalidSurveyException.class).hasMessageContaining("minRating");
        }
    }

    @Test void rejectsNullQuestionAndBlankChoiceOption() {
        assertThatThrownBy(() -> service.create(request(java.util.Arrays.asList((QuestionRequest) null))))
                .isInstanceOf(InvalidSurveyException.class);
        var q = new QuestionRequest(null, "Choose", QuestionType.SINGLE_CHOICE, false, 0, List.of(" "), null, null);
        assertThatThrownBy(() -> service.create(request(List.of(q)))).isInstanceOf(InvalidSurveyException.class);
    }

    @Test void doesNotAcceptClientGeneratedQuestionIds() {
        assertThatThrownBy(() -> service.create(request(List.of(text(UUID.randomUUID().toString())))))
                .isInstanceOf(InvalidSurveyException.class).hasMessageContaining("backend");
    }

    @Test void draftUpdateRetainsExistingIdsAndGeneratesOnlyNewIds() {
        var created = service.create(request(List.of(text(null))));
        var id = created.questions().getFirst().id();
        var updated = service.update(created.id(), request(List.of(text(id), text(null))));
        assertThat(updated.questions().getFirst().id()).isEqualTo(id);
        assertThat(updated.questions().getLast().id()).isNotEqualTo(id);
    }

    @Test void rejectsDuplicateAndUnknownIdsOnUpdate() {
        var created = service.create(request(List.of(text(null))));
        var id = created.questions().getFirst().id();
        assertThatThrownBy(() -> service.update(created.id(), request(List.of(text(id), text(id)))))
                .isInstanceOf(InvalidSurveyException.class).hasMessageContaining("unique");
        assertThatThrownBy(() -> service.update(created.id(), request(List.of(text(UUID.randomUUID().toString())))))
                .isInstanceOf(InvalidSurveyException.class).hasMessageContaining("unknown ID");
    }

    @Test void updatePreservesCreationMetadataAndUsesClockForUpdatedAt() {
        var created = service.create(request(List.of()));
        survey.setCreatedAt(NOW.minusSeconds(100));
        var request = new SurveyRequest("New title", null, null, List.of(), null, null, null, "someone else", null, null);
        var updated = service.update(created.id(), request);
        assertThat(updated.createdAt()).isEqualTo(NOW.minusSeconds(100));
        assertThat(updated.createdBy()).isEqualTo("lecturer");
        assertThat(updated.updatedAt()).isEqualTo(NOW);
        assertThat(updated.settings()).isEqualTo(new SurveySettingsDto(false, false, false, null));
    }

    @Test void publishesActiveAndClosesWhilePreservingIds() {
        var created = service.create(request(List.of(text(null))));
        var active = service.publish(created.id());
        assertThat(active.status()).isEqualTo(SurveyStatus.ACTIVE);
        assertThat(active.questions()).isEqualTo(created.questions());
        assertThat(service.close(created.id()).status()).isEqualTo(SurveyStatus.CLOSED);
    }

    @Test void futureStartPublishesScheduledAndMayBeClosed() {
        var created = service.create(dates(NOW.plusSeconds(60), NOW.plusSeconds(120)));
        assertThat(service.publish(created.id()).status()).isEqualTo(SurveyStatus.SCHEDULED);
        assertThat(service.close(created.id()).status()).isEqualTo(SurveyStatus.CLOSED);
    }

    @Test void cannotPublishExpiredSurvey() {
        var created = service.create(dates(null, NOW));
        assertThatThrownBy(() -> service.publish(created.id())).isInstanceOf(InvalidSurveyException.class);
        assertThat(survey.getStatus()).isEqualTo(SurveyStatus.DRAFT);
    }

    @Test void rejectsInvalidLifecycleTransitions() {
        var created = service.create(request(List.of(text(null))));
        assertThatThrownBy(() -> service.close(created.id())).isInstanceOf(SurveyConflictException.class);
        service.publish(created.id());
        assertThatThrownBy(() -> service.publish(created.id())).isInstanceOf(SurveyConflictException.class);
        service.close(created.id());
        assertThatThrownBy(() -> service.close(created.id())).isInstanceOf(SurveyConflictException.class);
        assertThatThrownBy(() -> service.publish(created.id())).isInstanceOf(SurveyConflictException.class);
    }

    @ParameterizedTest
    @EnumSource(value = SurveyStatus.class, names = {"ACTIVE", "SCHEDULED", "CLOSED", "ARCHIVED"})
    void publishedIdsCannotBeOmittedRemovedOrAdded(SurveyStatus status) {
        var created = service.create(request(List.of(text(null))));
        survey.setStatus(status);
        assertThatThrownBy(() -> service.update(created.id(), request(List.of(text(null)))))
                .isInstanceOf(SurveyConflictException.class);
        assertThatThrownBy(() -> service.update(created.id(), request(List.of())))
                .isInstanceOf(SurveyConflictException.class);
        assertThatThrownBy(() -> service.update(created.id(), request(List.of(text(created.questions().getFirst().id()), text(null)))))
                .isInstanceOf(SurveyConflictException.class);
        assertThat(survey.getQuestions().getFirst().getId()).isEqualTo(created.questions().getFirst().id());
    }

    @Test void publishedUpdateMayReorderAndEditWithoutChangingIds() {
        var created = service.create(request(List.of(text(null), text(null))));
        service.publish(created.id());
        var first = created.questions().getFirst().id();
        var last = created.questions().getLast().id();
        var updated = service.update(created.id(), request(List.of(text(last), text(first))));
        assertThat(updated.questions()).extracting(QuestionResponse::id).containsExactly(last, first);
        assertThat(updated.status()).isEqualTo(SurveyStatus.ACTIVE);
    }

    @Test void retrievesListsAndDeletes() {
        var created = service.create(request(List.of()));
        when(repository.findAll()).thenReturn(List.of(survey));
        assertThat(service.findById(created.id())).isEqualTo(created);
        assertThat(service.findAll()).containsExactly(created);
        service.delete(created.id());
        var deleted = ArgumentCaptor.forClass(Survey.class);
        verify(repository).delete(deleted.capture());
        assertThat(deleted.getValue().getId()).isEqualTo(created.id());
    }

    @ParameterizedTest
    @EnumSource(AudienceSelection.class)
    void supportsBothAudienceSelections(AudienceSelection audience) {
        var r = request(List.of());
        var input = new SurveyRequest(r.title(), null, null, List.of(), null, null, null, null, audience, TargetSource.CSV);
        var result = service.create(input);
        assertThat(result.audienceSelection()).isEqualTo(audience);
        assertThat(result.targetSource()).isEqualTo(TargetSource.CSV);
    }

    @ParameterizedTest
    @EnumSource(value = TargetSource.class, names = {"SCHOOL", "DEPARTMENT", "PROGRAM"})
    void futureTargetSourcesAreRejected(TargetSource source) {
        var input = new SurveyRequest("Survey", null, null, List.of(), null, null, null, null, AudienceSelection.TARGETED, source);
        assertThatThrownBy(() -> service.create(input)).isInstanceOf(InvalidSurveyException.class);
        verify(repository, never()).save(any());
    }

    @Test void allIdOperationsReturnNotFoundForMissingSurvey() {
        assertThatThrownBy(() -> service.findById("missing")).isInstanceOf(SurveyNotFoundException.class);
        assertThatThrownBy(() -> service.update("missing", request(List.of()))).isInstanceOf(SurveyNotFoundException.class);
        assertThatThrownBy(() -> service.delete("missing")).isInstanceOf(SurveyNotFoundException.class);
        assertThatThrownBy(() -> service.publish("missing")).isInstanceOf(SurveyNotFoundException.class);
        assertThatThrownBy(() -> service.close("missing")).isInstanceOf(SurveyNotFoundException.class);
    }
    @Test void publishedQuestionTypeCannotChange() {
        var created = service.create(request(List.of(text(null))));
        service.publish(created.id());
        var id = created.questions().getFirst().id();
        var changed = new QuestionRequest(id, "Changed", QuestionType.YES_NO, true, 1, List.of(), null, null);
        assertThatThrownBy(() -> service.update(created.id(), request(List.of(changed))))
                .isInstanceOf(SurveyConflictException.class);
    }
}
