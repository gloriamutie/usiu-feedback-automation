package com.usiu.feedback.response;
import java.util.*;
import java.time.Clock;
import com.mongodb.client.*;
import org.bson.Document;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.usiu.feedback.response.controller.SurveyReportController;
import com.usiu.feedback.response.dto.*;
import com.usiu.feedback.response.model.QuestionType;
import com.usiu.feedback.response.repository.ReportRepository;
import com.usiu.feedback.response.service.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@EnabledIfEnvironmentVariable(named = "TEST_MONGODB_URI", matches = ".+")
class ReportIntegrationTest {
    MongoClient client;
    MongoTemplate mongo;
    @BeforeEach void setup() {
        client = MongoClients.create(System.getenv("TEST_MONGODB_URI"));
        mongo = new MongoTemplate(client, "feedback_report_it_" + UUID.randomUUID().toString().replace("-", ""));
    }
    @AfterEach void cleanup() { if (mongo != null) mongo.getDb().drop(); if (client != null) client.close(); }
    @Test void pipelineAndHttpReportExcludeBlankAnswersAndIdentities() throws Exception {
        var docs = mongo.getCollection("survey_responses");
        docs.insertMany(List.of(
            new Document("surveyId", "s").append("recipientId", "private-person").append("answers", List.of(
                new Document("questionId", "text").append("value", "Better Wi-Fi"),
                new Document("questionId", "rating").append("value", 4))),
            new Document("surveyId", "s").append("answers", List.of(new Document("questionId", "text").append("value", "   "))),
            new Document("surveyId", "other").append("answers", List.of(new Document("questionId", "text").append("value", "Wrong survey")))));
        var repository = new ReportRepository(mongo);
        assertThat(repository.submissions("s")).isEqualTo(2);
        assertThat(repository.counts("s", List.of("text"), false).getFirst().get("count", Number.class).longValue()).isEqualTo(1);
        assertThat(repository.text("s", "text", 0, 20)).containsExactly("Better Wi-Fi");
        assertThat(repository.text("s", "text", 1, 20)).isEmpty();
        var metadata = mock(ReportSurveyClient.class);
        when(metadata.get("s")).thenReturn(new SurveyReportMetadata("s", "Title", null, null, "CLOSED", null, null,
                new SurveySettingsDto(false, false, false, null), List.of(
                new QuestionDefinition("rating", "Rate", QuestionType.RATING, true, 1, List.of(), 1, 5),
                new QuestionDefinition("text", "Comment", QuestionType.TEXT, false, 2, List.of(), null, null)), 2, 2, 0, 0, 2));
        var service = new SurveyReportService(metadata, repository, Clock.systemUTC(), 5, 15);
        var mvc = MockMvcBuilders.standaloneSetup(new SurveyReportController(service)).build();
        var body = mvc.perform(get("/api/v1/reports/surveys/s/questions"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.questions[0].average").value(4.0))
                .andExpect(jsonPath("$.questions[1].skippedCount").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("private-person", "recipientId", "Better Wi-Fi", "Wrong survey");
        docs.insertOne(new Document("surveyId", "s").append("answers", List.of(new Document("questionId", "rating").append("value", 2))));
        assertThat(service.summary("s").totalSubmissions()).isEqualTo(3);
        assertThat(service.questions("s").questions().getFirst().average()).isEqualTo(3.0);
    }
}
