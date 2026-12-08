package com.usiu.feedback.survey.controller;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.HashSet;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import com.usiu.feedback.survey.exception.GlobalExceptionHandler;
import com.usiu.feedback.survey.mapper.SurveyRecipientMapper;
import com.usiu.feedback.survey.model.SurveyRecipient;
import com.usiu.feedback.survey.repository.*;
import com.usiu.feedback.survey.service.*;
import static com.usiu.feedback.survey.SurveyFixtures.NOW;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SurveyRecipientControllerTest {
    private static ValidatorFactory validators;
    private LocalValidatorFactoryBean mvcValidator;
    private MockMvc mvc;
    private SurveyRecipientRepository recipients;
    private static final String ROOT = "/api/v1/surveys/survey-1/recipients";

    @BeforeAll static void validators() { validators = Validation.buildDefaultValidatorFactory(); }
    @AfterAll static void closeValidators() { validators.close(); }

    @BeforeEach void setup() {
        var surveys = mock(SurveyRepository.class);
        recipients = mock(SurveyRecipientRepository.class);
        when(surveys.existsById("survey-1")).thenReturn(true);
        var stored = new HashSet<String>();
        when(recipients.existsBySurveyIdAndEmail(anyString(), anyString()))
                .thenAnswer(invocation -> stored.contains(invocation.getArgument(0) + ":" + invocation.getArgument(1)));
        when(recipients.insert(any(SurveyRecipient.class))).thenAnswer(invocation -> {
            SurveyRecipient recipient = invocation.getArgument(0);
            recipient.setId("recipient-" + stored.size());
            stored.add(recipient.getSurveyId() + ":" + recipient.getEmail());
            return recipient;
        });
        var service = new SurveyRecipientService(surveys, recipients, new RecipientTokenService(),
                new RecipientCsvReader(), new SurveyRecipientMapper(), validators.getValidator(), Clock.fixed(NOW, ZoneOffset.UTC));
        mvcValidator = new LocalValidatorFactoryBean();
        mvcValidator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new SurveyRecipientController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).setValidator(mvcValidator)
                .setMessageConverters(new JacksonJsonHttpMessageConverter()).build();
    }

    @AfterEach void closeValidator() { mvcValidator.close(); }

    @Test void manualImportReturnsSafeDtosAndRepeatedImportIsIdempotent() throws Exception {
        String body = "{\"emails\":[\"Student1@usiu.ac.ke\",\" student1@usiu.ac.ke \",\"\"]}";
        mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.added").value(1))
                .andExpect(jsonPath("$.duplicates").value(1)).andExpect(jsonPath("$.ignoredBlank").value(1))
                .andExpect(jsonPath("$.recipients[0].surveyId").value("survey-1"))
                .andExpect(jsonPath("$.recipients[0].email").value("student1@usiu.ac.ke"))
                .andExpect(jsonPath("$.recipients[0].deliveryStatus").value("PENDING"))
                .andExpect(jsonPath("$.recipients[0].responseStatus").value("PENDING"))
                .andExpect(content().string(not(containsString("tokenHash"))))
                .andExpect(content().string(not(containsString("rawToken"))));
        mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.added").value(0))
                .andExpect(jsonPath("$.duplicates").value(2));
        verify(recipients, times(1)).insert(any(SurveyRecipient.class));
    }

    @Test void multipartCsvImportSharesManualDeduplication() throws Exception {
        mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON).content("{\"emails\":[\"a@usiu.ac.ke\"]}"))
                .andExpect(status().isOk());
        var file = new MockMultipartFile("file", "audience.csv", "text/csv",
                "email\na@usiu.ac.ke\nb@usiu.ac.ke\n\n".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart(ROOT + "/upload").file(file))
                .andExpect(status().isOk()).andExpect(jsonPath("$.added").value(1))
                .andExpect(jsonPath("$.duplicates").value(1)).andExpect(jsonPath("$.ignoredBlank").value(1))
                .andExpect(jsonPath("$.recipients[0].email").value("b@usiu.ac.ke"))
                .andExpect(content().string(not(containsString("tokenHash"))));
    }

    @Test void malformedEmailAndMissingEmailsReturnProblemDetails() throws Exception {
        for (String body : new String[]{"{}", "{\"emails\":[\"invalid\"]}", "{\"emails\":[null]}"}) {
            mvc.perform(post(ROOT).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        }
        verify(recipients, never()).insert(any(SurveyRecipient.class));
    }

    @Test void missingFileEmptyFileAndBadHeaderReturn400() throws Exception {
        mvc.perform(multipart(ROOT + "/upload")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Multipart field file is required"));
        for (String content : new String[]{"", "name\na@usiu.ac.ke", "email\ninvalid"}) {
            var file = new MockMultipartFile("file", "audience.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
            mvc.perform(multipart(ROOT + "/upload").file(file)).andExpect(status().isBadRequest());
        }
    }

    @Test void missingSurveyReturns404ForBothEndpoints() throws Exception {
        mvc.perform(post("/api/v1/surveys/missing/recipients").contentType(MediaType.APPLICATION_JSON)
                .content("{\"emails\":[\"a@usiu.ac.ke\"]}")).andExpect(status().isNotFound());
        var file = new MockMultipartFile("file", "email\na@usiu.ac.ke".getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/v1/surveys/missing/recipients/upload").file(file)).andExpect(status().isNotFound());
    }
}
