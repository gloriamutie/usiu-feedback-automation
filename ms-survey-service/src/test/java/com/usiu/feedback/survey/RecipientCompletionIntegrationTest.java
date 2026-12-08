package com.usiu.feedback.survey;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.usiu.feedback.survey.controller.*;
import com.usiu.feedback.survey.exception.GlobalExceptionHandler;
import com.usiu.feedback.survey.mapper.SurveyMapper;
import com.usiu.feedback.survey.model.*;
import com.usiu.feedback.survey.repository.*;
import com.usiu.feedback.survey.service.RecipientTokenService;
import static com.usiu.feedback.survey.SurveyFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfEnvironmentVariable(named = "TEST_MONGODB_URI", matches = ".+")
class RecipientCompletionIntegrationTest {
    private ConfigurableApplicationContext context;
    private MongoTemplate mongo;
    private SurveyRecipientRepository recipients;
    private SurveyRepository surveys;
    private MockMvc mvc;

    @BeforeEach void setup() {
        var database = "feedback_survey_it_" + UUID.randomUUID().toString().replace("-", "");
        context = new SpringApplicationBuilder(SurveyServiceApplication.class).web(WebApplicationType.NONE)
                .run("--spring.mongodb.uri=" + System.getenv("TEST_MONGODB_URI").replaceAll("/+$", "") + "/" + database + "?directConnection=true",
                        "--spring.data.mongodb.auto-index-creation=true");
        mongo = context.getBean(MongoTemplate.class);
        recipients = context.getBean(SurveyRecipientRepository.class);
        surveys = context.getBean(SurveyRepository.class);
        mvc = MockMvcBuilders.standaloneSetup(context.getBean(RecipientCompletionController.class), context.getBean(SurveyAccessController.class), context.getBean(InvitationCompletionController.class))
                .setControllerAdvice(context.getBean(GlobalExceptionHandler.class))
                .setMessageConverters(new JacksonJsonHttpMessageConverter()).build();
    }

    @AfterEach void cleanup() { if (mongo != null) mongo.getDb().drop(); if (context != null) context.close(); }

    @Test void completionIsIdempotentAndChangesTokenAccessPolicy() throws Exception {
        var survey = new Survey();
        new SurveyMapper().apply(request(List.of(text(null))), survey);
        survey.setStatus(SurveyStatus.ACTIVE);
        survey = surveys.insert(survey);
        var token = new RecipientTokenService().generate();
        var recipient = new SurveyRecipient();
        recipient.setSurveyId(survey.getId()); recipient.setEmail("a@usiu.ac.ke");
        recipient.setTokenHash(token.tokenHash()); recipient.setResponseStatus(ResponseStatus.PENDING);
        recipient = recipients.insert(recipient);
        mvc.perform(get("/internal/v1/survey-access/" + token.rawToken())).andExpect(status().isOk());
        var path = "/internal/v1/survey-access-fingerprints/" + token.tokenHash() + "/completed";
        mvc.perform(post(path)).andExpect(status().isNoContent());
        var completed = recipients.findById(recipient.getId()).orElseThrow();
        assertThat(completed.getResponseStatus()).isEqualTo(ResponseStatus.COMPLETED);
        assertThat(completed.getRespondedAt()).isNotNull();
        mvc.perform(post(path)).andExpect(status().isNoContent());
        assertThat(recipients.findById(recipient.getId()).orElseThrow().getRespondedAt()).isEqualTo(completed.getRespondedAt());
        mvc.perform(get("/internal/v1/survey-access/" + token.rawToken())).andExpect(status().isConflict());
        survey.setSettings(new SurveySettings(true, true, true, "Thanks")); surveys.save(survey);
        mvc.perform(get("/internal/v1/survey-access/" + token.rawToken())).andExpect(status().isOk());
    }

    @Test void missingRecipientReturns404() throws Exception {
        mvc.perform(post("/internal/v1/recipients/missing/completed")).andExpect(status().isNotFound());
    }
}
