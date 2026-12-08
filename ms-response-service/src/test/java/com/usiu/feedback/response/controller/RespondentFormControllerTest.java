package com.usiu.feedback.response.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.*;

class RespondentFormControllerTest {
    @Test void servesInvitationPageWithoutEmbeddingOrCachingTheToken() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new RespondentFormController()).build();
        mvc.perform(get("/survey/private-invitation-token")).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Content-Security-Policy", containsString("connect-src 'self'")))
                .andExpect(content().string(containsString("/respondent/survey.js")))
                .andExpect(content().string(not(containsString("private-invitation-token"))));
    }

    @Test void missingTokenRoutesStillServeHelpfulPage() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new RespondentFormController()).build();
        mvc.perform(get("/survey")).andExpect(status().isOk());
        mvc.perform(get("/survey/")).andExpect(status().isOk());
    }
}
