package com.usiu.feedback.response.config;

import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import com.usiu.feedback.response.ResponseServiceApplication;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OpenApiDocumentationTest {
    private ConfigurableApplicationContext context;
    private MockMvc mvc;
    private JsonNode spec;
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeAll void startApplication() throws Exception {
        context = new SpringApplicationBuilder(ResponseServiceApplication.class).run("--server.port=0",
                "--spring.data.mongodb.auto-index-creation=false", "--feedback.completion-retry-enabled=false");
        mvc = MockMvcBuilders.webAppContextSetup((WebApplicationContext) context).build();
        var body = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        spec = json.readTree(body);
    }

    @AfterAll void closeApplication() { if (context != null) context.close(); }

    @Test void servesSwaggerUiAndItsConfiguration() throws Exception {
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
        var html = mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("Swagger UI");
        mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk());
    }

    @Test void everyDocumentedEndpointHasExamplesDescriptionsAndExactStatuses() throws Exception {
        var documentation = json.readTree(new ClassPathResource("Swagger/documentation.json").getInputStream());
        assertThat(spec.path("openapi").asString()).startsWith("3.");
        int operations = 0;
        for (var endpoint : documentation.path("endpoints")) {
            var operation = spec.path("paths").path(endpoint.path("path").asString()).path(endpoint.path("method").asString().toLowerCase());
            assertThat(operation.isMissingNode()).as(endpoint.path("path").asString()).isFalse();
            assertThat(operation.path("summary").asString()).isEqualTo(endpoint.path("summary").asString());
            assertThat(operation.path("description").asString()).isNotBlank();
            assertThat(operation.path("responses").propertyNames()).containsExactlyInAnyOrderElementsOf(endpoint.path("responses").propertyNames());
            for (String code : endpoint.path("responses").propertyNames()) {
                var response = operation.path("responses").path(code);
                assertThat(response.path("description").asString()).isNotBlank();
                if (code.equals("204")) { assertThat(response.has("content")).isFalse(); continue; }
                var media = response.path("content").iterator().next();
                assertThat(media.path("examples").size()).isPositive();
                assertThat(media.path("schema").isMissingNode()).isFalse();
            }
            if (!endpoint.path("requests").isEmpty()) {
                var media = operation.path("requestBody").path("content").path("application/json");
                assertThat(media.path("examples").size()).isPositive();
                assertThat(media.path("schema").isMissingNode()).isFalse();
            }
            operations++;
        }
        int actual = 0;
        for (var path : spec.path("paths")) for (String method : path.propertyNames()) {
            if (List.of("get", "post", "put", "delete", "patch").contains(method)) actual++;
        }
        assertThat(actual).isEqualTo(operations);
    }

    @Test void successfulResponsesKeepTheirGeneratedDtoSchemas() {
        var schemas = spec.path("components").path("schemas");
        assertThat(schemas.path("AnswerRequest").path("properties").path("value").path("oneOf").size()).isEqualTo(4);
        assertThat(schemas.path("PublicSurveyResponse").path("properties").has("recipientId")).isFalse();
        assertThat(spec.path("paths").path("/api/v1/public/surveys/{token}/responses").path("post")
                .path("responses").path("200").path("content").path("application/json").path("schema").path("$ref").asString())
                .endsWith("/SubmissionResponse");
    }
    @Test void servesRespondentAssetsAndKeepsTheHtmlRouteOutOfTheRestSpecification() throws Exception {
        mvc.perform(get("/survey/example-token")).andExpect(status().isOk());
        mvc.perform(get("/respondent/survey.css")).andExpect(status().isOk());
        mvc.perform(get("/respondent/survey.js")).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("javascript")));
        mvc.perform(get("/respondent/survey-core.mjs")).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("javascript")));
        assertThat(spec.path("paths").has("/survey/{token}")).isFalse();
    }

}
