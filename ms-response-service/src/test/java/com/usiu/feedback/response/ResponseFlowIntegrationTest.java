package com.usiu.feedback.response;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import tools.jackson.databind.json.JsonMapper;
import com.usiu.feedback.response.controller.PublicSurveyController;
import com.usiu.feedback.response.exception.GlobalExceptionHandler;
import com.usiu.feedback.response.mapper.ResponseMapper;
import com.usiu.feedback.response.repository.SurveyResponseRepository;
import com.usiu.feedback.response.service.CompletionNotifier;
import com.usiu.feedback.response.service.LegacyResponseMigration;
import com.usiu.feedback.response.service.SubmissionFingerprintService;
import com.usiu.feedback.response.repository.CompletionNotificationRepository;
import com.usiu.feedback.response.model.SubmissionFingerprint;
import com.usiu.feedback.response.exception.ApiException;
import org.bson.Document;
import static com.usiu.feedback.response.ResponseFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Real MongoDB + actual RestClient HTTP transport; all data is isolated in a random test DB.
@EnabledIfEnvironmentVariable(named = "TEST_MONGODB_URI", matches = ".+")
class ResponseFlowIntegrationTest {
    private HttpServer upstream;
    private ConfigurableApplicationContext context;
    private MongoTemplate mongo;
    private SurveyResponseRepository repository;
    private LocalValidatorFactoryBean mvcValidator;
    private MockMvc mvc;
    private final JsonMapper json = JsonMapper.builder().build();
    private final AtomicInteger completionStatus = new AtomicInteger(204);
    private final AtomicInteger accessStatus = new AtomicInteger(200);
    private final AtomicInteger completions = new AtomicInteger();
    private boolean multiple;
    private static final String PATH = "/api/v1/public/surveys/test-token";

    @BeforeEach void setup() throws Exception {
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/internal/v1/survey-access/", exchange -> {
            assertThat(exchange.getRequestMethod()).isEqualTo("GET");
            assertThat(exchange.getRequestURI().getPath()).startsWith("/internal/v1/survey-access/test-token");
            byte[] body = json.writeValueAsBytes(survey(multiple));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(accessStatus.get(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        upstream.createContext("/internal/v1/survey-access-fingerprints/", exchange -> {
            assertThat(exchange.getRequestMethod()).isEqualTo("POST");
            completions.incrementAndGet();
            exchange.sendResponseHeaders(completionStatus.get(), -1);
            exchange.close();
        });
        upstream.createContext("/internal/v1/recipients/recipient-1/completed", exchange -> {
            completions.incrementAndGet();
            exchange.sendResponseHeaders(completionStatus.get(), -1); exchange.close();
        });
        upstream.start();
        String database = "feedback_response_it_" + UUID.randomUUID().toString().replace("-", "");
        String uri = System.getenv("TEST_MONGODB_URI").replaceAll("/+$", "") + "/" + database + "?directConnection=true";
        context = new SpringApplicationBuilder(ResponseServiceApplication.class).web(WebApplicationType.NONE)
                .run("--spring.mongodb.uri=" + uri, "--feedback.completion-retry-enabled=false",
                        "--feedback.survey-service-base-url=http://127.0.0.1:" + upstream.getAddress().getPort(),
                        "--spring.data.mongodb.auto-index-creation=true",
                        "--feedback.submission-fingerprint-secret=test-only-secret-for-privacy-integration-32-bytes");
        mongo = context.getBean(MongoTemplate.class);
        repository = context.getBean(SurveyResponseRepository.class);
        mvcValidator = new LocalValidatorFactoryBean(); mvcValidator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(context.getBean(PublicSurveyController.class))
                .setControllerAdvice(context.getBean(GlobalExceptionHandler.class)).setValidator(mvcValidator)
                .setMessageConverters(new JacksonJsonHttpMessageConverter()).build();
    }

    @AfterEach void cleanup() {
        if (mongo != null) mongo.getDb().drop();
        if (context != null) context.close();
        if (mvcValidator != null) mvcValidator.close();
        if (upstream != null) upstream.stop(0);
    }

    private int submit() throws Exception {
        return mvc.perform(post(PATH + "/responses").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(valid()))).andReturn().getResponse().getStatus();
    }

    @Test void loadsSurveyStoresAllValueTypesAndNotifiesOverHttp() throws Exception {
        var body = mvc.perform(get(PATH)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.recipientId").doesNotExist()).andExpect(jsonPath("$.questions[0].id").value("text"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("tokenHash", "recipient-1");
        mvc.perform(post(PATH + "/responses").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(valid())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Thank you for your feedback."));
        assertThat(repository.count()).isEqualTo(1);
        assertThat(mongo.indexOps(com.usiu.feedback.response.model.SurveyResponse.class).getIndexInfo())
                .extracting(index -> index.getName()).contains("response_survey_id");
        var saved = repository.findAll().getFirst();
        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getRecipientId()).isNull();
        assertThat(context.getBean(CompletionNotificationRepository.class).count()).isZero();
        assertAnonymousDocuments();
        assertThat(saved.getSubmittedAt()).isNotNull();
        assertThat(saved.getAnswers().get(0).value()).isEqualTo("ICT Support");
        assertThat(saved.getAnswers().get(3).value()).isEqualTo(List.of("A", "B"));
        assertThat(saved.getAnswers().get(4).value()).isEqualTo(4);
        assertThat(saved.getAnswers().get(5).value()).isEqualTo(false);
        assertThat(completions.get()).isEqualTo(1);
    }

    @Test void concurrentSingleSubmissionsHaveOnlyOneWinnerAndRealIndexRejectsDuplicates() throws Exception {
        var one = CompletableFuture.supplyAsync(() -> { try { return submit(); } catch (Exception e) { throw new RuntimeException(e); } });
        var two = CompletableFuture.supplyAsync(() -> { try { return submit(); } catch (Exception e) { throw new RuntimeException(e); } });
        assertThat(List.of(one.get(), two.get())).containsExactlyInAnyOrder(200, 409);
        assertThat(repository.count()).isEqualTo(1);
        String key = context.getBean(SubmissionFingerprintService.class).fingerprint("survey-1", "recipient-1");
        assertThatThrownBy(() -> mongo.insert(new SubmissionFingerprint(key, "survey-1"))).isInstanceOf(DuplicateKeyException.class);
        // A freshly issued access token for the same recipient must still be rejected.
        mvc.perform(post(PATH.replace("test-token", "test-token-rotated") + "/responses")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(valid())))
                .andExpect(status().isConflict());
    }

    @Test void multipleResponsesDoNotStoreSparseUniqueKeyAndBothPersist() throws Exception {
        multiple = true;
        assertThat(submit()).isEqualTo(200);
        assertThat(submit()).isEqualTo(200);
        assertThat(repository.count()).isEqualTo(2);
        assertAnonymousDocuments();
        assertThat(mongo.getCollection("submission_fingerprints").countDocuments()).isEqualTo(1);
    }

    @Test void pendingNotificationSurvivesFailureAndCanBeRetriedWithoutAnotherSubmission() throws Exception {
        completionStatus.set(500);
        assertThat(submit()).isEqualTo(200);
        var saved = repository.findAll().getFirst();
        var notices = context.getBean(CompletionNotificationRepository.class);
        assertThat(notices.count()).isEqualTo(1);
        assertAnonymousDocuments();
        mongo.getCollection("completion_notifications").find().forEach(document ->
                assertThat(document).doesNotContainKeys("recipientId", "surveyId", "responseId", "answers", "submittedAt"));
        assertThat(submit()).isEqualTo(409);
        completionStatus.set(204);
        context.getBean(CompletionNotifier.class).attempt(notices.findAll().getFirst());
        assertThat(notices.count()).isZero();
        assertThat(repository.count()).isEqualTo(1);
        assertThat(completions.get()).isEqualTo(2);
    }

    @Test void invalidAnswersAndUpstreamErrorsNeverPersist() throws Exception {
        mvc.perform(post(PATH + "/responses").contentType(MediaType.APPLICATION_JSON)
                .content("{\"answers\":[{\"questionId\":\"unknown\",\"value\":4}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH + "/responses").contentType(MediaType.APPLICATION_JSON).content("{\"answers\":null}"))
                .andExpect(status().isBadRequest());
        for (int status : new int[]{404, 409, 410, 500}) {
            accessStatus.set(status);
            var result = mvc.perform(get(PATH)).andExpect(status().is(status == 500 ? 503 : status))
                    .andReturn().getResponse().getContentAsString();
            assertThat(result).doesNotContain("test-token", "recipient-1");
        }
        assertThat(repository.count()).isZero();
        assertThat(completions.get()).isZero();
    }
    private void assertAnonymousDocuments() {
        mongo.getCollection("survey_responses").find().forEach(document -> assertThat(document)
                .doesNotContainKeys("recipientId", "email", "recipientEmail", "tokenHash", "tokenFingerprint", "singleSubmissionKey", "completionPending", "notificationId"));
        mongo.getCollection("submission_fingerprints").find().forEach(document -> assertThat(document)
                .doesNotContainKeys("recipientId", "email", "responseId", "submittedAt", "tokenHash"));
    }

    @Test void multiThenSinglePolicyStillRejectsExistingInvitation() throws Exception {
        multiple = true; assertThat(submit()).isEqualTo(200);
        multiple = false; assertThat(submit()).isEqualTo(409);
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test void wrongFingerprintKeyFailsClosed() throws Exception {
        assertThat(submit()).isEqualTo(200);
        var wrong = new SubmissionFingerprintService("different-test-only-privacy-secret-of-32-bytes", mongo);
        assertThatThrownBy(wrong::verifyKeyBinding).isInstanceOf(ApiException.class);
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test void outboxInsertFailureRollsBackBothAnswersAndDuplicateMarker() throws Exception {
        if (!mongo.collectionExists("completion_notifications")) mongo.createCollection("completion_notifications");
        mongo.executeCommand(new Document("collMod", "completion_notifications").append("validator",
                new Document("$jsonSchema", new Document("required", List.of("forceFailure")))));
        assertThat(submit()).isEqualTo(503);
        assertThat(repository.count()).isZero();
        assertThat(mongo.getCollection("submission_fingerprints").countDocuments()).isZero();
        mongo.executeCommand(new Document("collMod", "completion_notifications").append("validator", new Document()));
        assertThat(submit()).isEqualTo(200);
    }

    @Test void explicitMigrationRemovesOldIdentityAndKeepsDuplicateProtection() throws Exception {
        var legacy = new Document("surveyId", "survey-1").append("recipientId", "recipient-1")
                .append("answers", List.of(new Document("questionId", "text").append("value", "saved answer")))
                .append("submittedAt", java.util.Date.from(NOW)).append("completionPending", true)
                .append("singleSubmissionKey", "survey-1:recipient-1").append("email", "private@usiu.ac.ke");
        mongo.getCollection("survey_responses").insertOne(legacy);
        assertThat(submit()).isEqualTo(503);
        var migration = context.getBean(LegacyResponseMigration.class);
        assertThat(migration.migrate(false)).isEqualTo(1);
        assertThat(mongo.getCollection("survey_responses").find().first()).containsKey("recipientId");
        assertThat(migration.migrate(true)).isEqualTo(1);
        assertAnonymousDocuments();
        assertThat(repository.count()).isEqualTo(1);
        assertThat(repository.findAll().getFirst().getAnswers().getFirst().value()).isEqualTo("saved answer");
        assertThat(submit()).isEqualTo(409);
        assertThat(completions.get()).isEqualTo(1);
    }

}
