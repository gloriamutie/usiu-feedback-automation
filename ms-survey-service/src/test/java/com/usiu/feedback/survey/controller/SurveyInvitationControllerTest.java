package com.usiu.feedback.survey.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.usiu.feedback.survey.dto.InvitationSendResponse;
import com.usiu.feedback.survey.exception.*;
import com.usiu.feedback.survey.service.SurveyInvitationService;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SurveyInvitationControllerTest {
    private SurveyInvitationService service;
    private MockMvc mvc;

    @BeforeEach void setup() {
        service = mock(SurveyInvitationService.class);
        mvc = MockMvcBuilders.standaloneSetup(new SurveyInvitationController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new JacksonJsonHttpMessageConverter()).build();
    }

    @Test void sendReturnsBatchSummary() throws Exception {
        when(service.send("s1")).thenReturn(new InvitationSendResponse(2, 1, 0));
        mvc.perform(post("/api/v1/surveys/s1/send")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(2)).andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.skipped").value(0));
        verify(service).send("s1");
    }

    @Test void sendUsesStandardErrorResponses() throws Exception {
        when(service.send("missing")).thenThrow(new SurveyNotFoundException("Not found"));
        mvc.perform(post("/api/v1/surveys/missing/send")).andExpect(status().isNotFound());
        when(service.send("draft")).thenThrow(new SurveyConflictException("Not active"));
        mvc.perform(post("/api/v1/surveys/draft/send")).andExpect(status().isConflict());
        when(service.send("unconfigured")).thenThrow(new InvitationConfigurationException("Configure MAIL_FROM"));
        mvc.perform(post("/api/v1/surveys/unconfigured/send")).andExpect(status().isServiceUnavailable());
    }
}
