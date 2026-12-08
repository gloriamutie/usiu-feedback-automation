package com.usiu.feedback.response.controller;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.usiu.feedback.response.service.SurveyReportService;
import com.usiu.feedback.response.exception.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class SurveyReportControllerTest {
    @Test void reportRoutesAreNonCacheableAndPropagateNotFound() throws Exception {
        var service = mock(SurveyReportService.class);
        when(service.summary("missing")).thenThrow(new ApiException(404, "Survey not found"));
        var mvc = MockMvcBuilders.standaloneSetup(new SurveyReportController(service))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/api/v1/reports/surveys/missing/summary")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/reports/surveys/s/questions"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get("/api/v1/reports/surveys/s/questions/text/answers?page=2&size=10"))
                .andExpect(status().isOk());
        verify(service).answers("s", "text", 2, 10);
    }
}
