package com.usiu.feedback.survey.controller;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;
import com.usiu.feedback.survey.dto.*;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.model.QuestionType;
import com.usiu.feedback.survey.service.SurveyAccessService;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SurveyAccessControllerTest {
    private SurveyAccessService service;
    private MockMvc mvc;
    private static final String ROOT = "/internal/v1/survey-access/";

    @BeforeEach void setup() {
        service = mock(SurveyAccessService.class);
        mvc = MockMvcBuilders.standaloneSetup(new SurveyAccessController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter()).build();
    }

    @Test void returnsExactAccessContractWithoutRecipientOrPersistenceDetails() throws Exception {
        var question = new QuestionResponse("question-uuid", "Choose", QuestionType.SINGLE_CHOICE,
                true, 1, List.of("A", "B"), null, null);
        when(service.validate("secret-token")).thenReturn(new SurveyAccessResponse("survey-1", "recipient-1",
                "Course feedback", "Please share feedback", List.of(question), new SurveySettingsDto(true, false, true, "Thank you")));
        var result = mvc.perform(get(ROOT + "secret-token")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.surveyId").value("survey-1"))
                .andExpect(jsonPath("$.recipientId").value("recipient-1"))
                .andExpect(jsonPath("$.questions[0].id").value("question-uuid"))
                .andExpect(jsonPath("$.settings.anonymous").value(true))
                .andExpect(jsonPath("$.settings.allowMultipleResponses").value(false))
                .andExpect(jsonPath("$.settings.showThankYouMessage").value(true))
                .andExpect(jsonPath("$.settings.thankYouMessage").value("Thank you"))
                .andReturn();
        var body = result.getResponse().getContentAsString();
        var fields = JsonMapper.builder().build().readTree(body).propertyNames();
        assertThat(fields).containsExactlyInAnyOrder("surveyId", "recipientId", "title", "description", "questions", "settings");
        assertThat(body).doesNotContain("email", "tokenHash", "secret-token", "createdBy", "version", "_id", "_class", "deliveryStatus", "invitationInProgress");
        verify(service).validate("secret-token");
    }

    @Test void invalidTokenReturns404AndNeverEchoesBearerToken() throws Exception {
        when(service.validate("invalid-secret")).thenThrow(new SurveyAccessNotFoundException("Invalid survey access token"));
        var result = mvc.perform(get(ROOT + "invalid-secret")).andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.instance").value("/internal/v1/survey-access"))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("invalid-secret");
    }

    @Test void unavailableSurveyReturns410() throws Exception {
        when(service.validate("expired-secret")).thenThrow(new SurveyUnavailableException("Survey is not active or is outside its response period"));
        mvc.perform(get(ROOT + "expired-secret")).andExpect(status().isGone())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value(410))
                .andExpect(jsonPath("$.instance").value("/internal/v1/survey-access"));
    }

    @Test void completedSingleResponseReturns409() throws Exception {
        when(service.validate("completed-secret")).thenThrow(new SurveyResponseCompletedException("A response has already been completed for this invitation"));
        mvc.perform(get(ROOT + "completed-secret")).andExpect(status().isConflict())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value(409));
    }
}
