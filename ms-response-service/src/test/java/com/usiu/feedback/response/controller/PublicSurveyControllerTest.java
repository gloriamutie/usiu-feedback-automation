package com.usiu.feedback.response.controller;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.usiu.feedback.response.exception.GlobalExceptionHandler;
import com.usiu.feedback.response.service.ResponseService;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PublicSurveyControllerTest {
    @Test void unexpectedFailuresReturnGenericNonCacheableErrorWithoutToken() throws Exception {
        var service = mock(ResponseService.class);
        when(service.getSurvey("private-token")).thenThrow(new IllegalStateException("private-token internal failure"));
        var mvc = MockMvcBuilders.standaloneSetup(new PublicSurveyController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        var result = mvc.perform(get("/api/v1/public/surveys/private-token"))
                .andExpect(status().isInternalServerError()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.detail").value("Unexpected response service error"))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("private-token", "internal failure");
    }
}
