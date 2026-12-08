package com.usiu.feedback.survey.controller;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.usiu.feedback.survey.exception.GlobalExceptionHandler;
import com.usiu.feedback.survey.mapper.SurveyMapper;
import com.usiu.feedback.survey.model.Survey;
import com.usiu.feedback.survey.repository.SurveyRepository;
import com.usiu.feedback.survey.service.SurveyService;
import static com.usiu.feedback.survey.SurveyFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SurveyControllerTest {
    private static ValidatorFactory validators;
    private LocalValidatorFactoryBean mvcValidator;
    private MockMvc mvc;
    private SurveyRepository repository;
    private Map<String, Survey> documents;
    private final JsonMapper json = JsonMapper.builder().build();
    private static final String ROOT = "/api/v1/surveys";

    @BeforeAll static void validators() { validators = Validation.buildDefaultValidatorFactory(); }
    @AfterAll static void closeValidators() { validators.close(); }

    @BeforeEach void setup() {
        repository = mock(SurveyRepository.class);
        documents = new HashMap<>();
        when(repository.save(any(Survey.class))).thenAnswer(invocation -> {
            Survey survey = invocation.getArgument(0);
            if (survey.getId() == null) survey.setId("survey-1");
            documents.put(survey.getId(), survey);
            return survey;
        });
        when(repository.findById(anyString())).thenAnswer(invocation -> Optional.ofNullable(documents.get(invocation.getArgument(0))));
        when(repository.findAll()).thenAnswer(invocation -> List.copyOf(documents.values()));
        doAnswer(invocation -> { documents.remove(((Survey) invocation.getArgument(0)).getId()); return null; })
                .when(repository).delete(any(Survey.class));
        var service = new SurveyService(repository, new SurveyMapper(), validators.getValidator(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        mvcValidator = new LocalValidatorFactoryBean();
        mvcValidator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new SurveyController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(mvcValidator)
                .setMessageConverters(new JacksonJsonHttpMessageConverter()).build();
    }

    @AfterEach void closeMvcValidator() { mvcValidator.close(); }

    private JsonNode createSurvey() throws Exception {
        var result = mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(request(List.of(text(null))))))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", ROOT + "/survey-1"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists())
                .andExpect(jsonPath("$.version").doesNotExist())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    @Test void completeCrudAndLifecycleThroughJsonApi() throws Exception {
        var created = createSurvey();
        var questionId = created.path("questions").get(0).path("id").asString();
        mvc.perform(get(ROOT)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("survey-1"));
        mvc.perform(get(ROOT + "/survey-1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.questions[0].id").value(questionId));
        mvc.perform(put(ROOT + "/survey-1").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(request(List.of(text(questionId))))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.questions[0].id").value(questionId));
        mvc.perform(post(ROOT + "/survey-1/publish")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.questions[0].id").value(questionId));
        mvc.perform(post(ROOT + "/survey-1/close")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        mvc.perform(delete(ROOT + "/survey-1")).andExpect(status().isNoContent())
                .andExpect(content().string(""));
        mvc.perform(get(ROOT + "/survey-1")).andExpect(status().isNotFound());
    }

    @Test void blankTitleAndNestedValidationReturnProblemDetails() throws Exception {
        mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("title")));
        mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Survey\",\"questions\":[{\"text\":\"\",\"type\":\"TEXT\"}]}"))
                .andExpect(status().isBadRequest());
        verify(repository, never()).save(any());
    }

    @Test void invalidQuestionRulesAndDatesReturnBadRequest() throws Exception {
        for (String question : List.of(
                "{\"text\":\"Rate\",\"type\":\"RATING\"}",
                "{\"text\":\"Choose\",\"type\":\"SINGLE_CHOICE\"}",
                "{\"text\":\"Choose\",\"type\":\"MULTIPLE_CHOICE\",\"options\":[]}")) {
            mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"Survey\",\"questions\":[" + question + "]}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(dates(NOW.plusSeconds(10), NOW))))
                .andExpect(status().isBadRequest());
    }

    @Test void invalidJsonEnumsAndDatesReturnBadRequest() throws Exception {
        for (String body : List.of("{broken", "{\"title\":\"Survey\",\"startDate\":\"not-a-date\"}",
                "{\"title\":\"Survey\",\"questions\":[{\"text\":\"Question\",\"type\":\"UNKNOWN\"}]}")) {
            mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Invalid JSON body, enum value, or date format"));
        }
    }

    @Test void missingSurveyReturns404ForEveryIdEndpoint() throws Exception {
        mvc.perform(get(ROOT + "/missing")).andExpect(status().isNotFound());
        mvc.perform(put(ROOT + "/missing").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Update\"}")).andExpect(status().isNotFound());
        mvc.perform(delete(ROOT + "/missing")).andExpect(status().isNotFound());
        mvc.perform(post(ROOT + "/missing/publish")).andExpect(status().isNotFound());
        mvc.perform(post(ROOT + "/missing/close")).andExpect(status().isNotFound());
    }

    @Test void lifecycleAndPublishedQuestionChangesReturnConflict() throws Exception {
        createSurvey();
        mvc.perform(post(ROOT + "/survey-1/close")).andExpect(status().isConflict());
        mvc.perform(post(ROOT + "/survey-1/publish")).andExpect(status().isOk());
        mvc.perform(post(ROOT + "/survey-1/publish")).andExpect(status().isConflict());
        mvc.perform(put(ROOT + "/survey-1").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(request(List.of(text(null))))))
                .andExpect(status().isConflict());
        mvc.perform(put(ROOT + "/survey-1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Update\",\"questions\":[]}"))
                .andExpect(status().isConflict());
    }

    @Test void emptyDraftCannotBePublished() throws Exception {
        mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Empty\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post(ROOT + "/survey-1/publish")).andExpect(status().isBadRequest());
    }

    @Test void duplicateIdsOnUpdateReturnBadRequest() throws Exception {
        var id = createSurvey().path("questions").get(0).path("id").asString();
        mvc.perform(put(ROOT + "/survey-1").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(request(List.of(text(id), text(id))))))
                .andExpect(status().isBadRequest());
    }

    @Test void concurrentWritesReturnConflict() throws Exception {
        createSurvey();
        when(repository.save(any(Survey.class))).thenThrow(new OptimisticLockingFailureException("stale"));
        mvc.perform(post(ROOT + "/survey-1/publish")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("concurrently")));
    }
}
