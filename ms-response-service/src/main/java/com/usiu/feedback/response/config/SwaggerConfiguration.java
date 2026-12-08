package com.usiu.feedback.response.config;


import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.responses.*;

/** Generated controller schemas plus curated frontend integration guidance and runnable examples. */
@Configuration
public class SwaggerConfiguration {
    @Bean
    public OpenAPI feedbackOpenApi() throws IOException {
        var metadata = JsonMapper.builder().build().readValue(
                new ClassPathResource("Swagger/documentation.json").getContentAsByteArray(), Documentation.class);
        return new OpenAPI().info(new Info().title(metadata.title()).version("v1").description(metadata.description()));
    }

    @Bean
    public OpenApiCustomizer frontendDocumentation() throws IOException {
        var documentation = JsonMapper.builder().build().readValue(
                new ClassPathResource("Swagger/documentation.json").getContentAsByteArray(), Documentation.class);
        return api -> {
            api.getComponents().addSchemas("ApiProblem", new ObjectSchema()
                    .description("RFC 9457 ProblemDetail error. Check HTTP status; detail is human-readable, not an error code.")
                    .addProperty("type", new StringSchema().example("about:blank"))
                    .addProperty("title", new StringSchema().example("Bad Request"))
                    .addProperty("status", new IntegerSchema().example(400))
                    .addProperty("detail", new StringSchema().example("All required questions must be answered"))
                    .addProperty("instance", new StringSchema().description("Request identifier; token-based errors use a fixed path to avoid echoing the token.")));
            documentation.schemas().forEach((schemaName, fields) -> {
                var schema = api.getComponents().getSchemas().get(schemaName);
                if (schema != null && schema.getProperties() != null) fields.forEach((name, description) -> {
                    var field = (Schema<?>) schema.getProperties().get(name);
                    if (field != null) field.setDescription(description);
                });
            });
            // Explicit OpenAPI 3.1 null unions keep DTO examples and generated frontend types accurate.
            api.getComponents().getSchemas().forEach((name, schema) -> {
                if (schema.getProperties() == null) return;
                for (String field : List.of("description", "department", "createdBy", "startDate", "endDate",
                        "sentAt", "respondedAt", "thankYouMessage", "minRating", "maxRating")) {
                    var original = (Schema<?>) schema.getProperties().get(field);
                    if (original != null) schema.addProperty(field, nullable(original));
                }
                var optional = name.equals("SurveyRequest") ? List.of("questions", "settings")
                        : name.equals("QuestionRequest") ? List.of("id", "options") : List.<String>of();
                optional.forEach(field -> {
                    var original = (Schema<?>) schema.getProperties().get(field);
                    if (original != null) schema.addProperty(field, nullable(original));
                });
            });
            var answer = api.getComponents().getSchemas().get("AnswerRequest");
            if (answer != null) answer.addProperty("value", new ComposedSchema().oneOf(List.of(
                    new StringSchema(), new NumberSchema(), new BooleanSchema(), new ArraySchema().items(new StringSchema())))
                    .description("Required non-null value. Type must match the question: string for text/single choice, string array for multiple choice, number for rating, boolean for YES_NO. false and 0 count as supplied values."));
            for (var endpoint : documentation.endpoints()) {
                var method = PathItem.HttpMethod.valueOf(endpoint.method());
                var path = api.getPaths().get(endpoint.path());
                if (path == null && endpoint.path().equals("/actuator/health")) {
                    path = new PathItem(); path.setGet(new Operation()); api.path(endpoint.path(), path);
                }
                if (path == null || path.readOperationsMap().get(method) == null) {
                    throw new IllegalStateException("OpenAPI documentation references an unmapped route: " + endpoint.path());
                }
                var operation = path.readOperationsMap().get(method);
                operation.setOperationId(endpoint.operationId());
                operation.setSummary(endpoint.summary());
                operation.setDescription(endpoint.description());
                operation.setTags(List.of(endpoint.tag()));
                if (operation.getParameters() != null) operation.getParameters().forEach(parameter -> {
                    switch (parameter.getName()) {
                        case "surveyId" -> { parameter.setDescription("Survey ID returned by Create Survey; do not use the survey title."); parameter.setExample("507f1f77bcf86cd799439011"); }
                        case "recipientId" -> { parameter.setDescription("Internal recipient ID; never expose it in the public survey UI."); parameter.setExample("507f191e810c19729de860ea"); }
                        case "token" -> { parameter.setDescription("Raw case-sensitive invitation token from the email link. Pass unchanged; never hash it in the frontend or log it."); parameter.setExample("demo-token-use-the-real-invitation-value"); }
                        case "fingerprint" -> { parameter.setDescription("Internal lowercase SHA-256 hex digest, not a raw access token. Frontends must not call this route."); parameter.setExample("a".repeat(64)); }
                        default -> { }
                    }
                });
                if (!endpoint.requests().isEmpty() && operation.getRequestBody() != null) {
                    operation.getRequestBody().getContent().values().forEach(media -> endpoint.requests().forEach((name, value) ->
                            media.addExamples(name, new Example().value(value))));
                }
                Schema<?> successSchema = null;
                if (operation.getResponses() != null) {
                    for (var response : operation.getResponses().values()) {
                        if (response.getContent() != null && !response.getContent().isEmpty()) {
                            successSchema = response.getContent().values().iterator().next().getSchema(); break;
                        }
                    }
                }
                var responses = new ApiResponses();
                for (var entry : endpoint.responses().entrySet()) {
                    var details = entry.getValue();
                    var response = new ApiResponse().description(details.description());
                    int status = Integer.parseInt(entry.getKey());
                    if (status != 204) {
                        var schema = status >= 400 ? new Schema<>().$ref("#/components/schemas/ApiProblem") : successSchema;
                        if (endpoint.path().equals("/actuator/health")) schema = new ObjectSchema().addProperty("status", new StringSchema());
                        if (details.mediaType() != null && status >= 400) {
                            schema = new ObjectSchema().description("Spring Boot framework/server error envelope.")
                                    .addProperty("timestamp", new StringSchema().format("date-time"))
                                    .addProperty("status", new IntegerSchema()).addProperty("error", new StringSchema())
                                    .addProperty("path", new StringSchema());
                        }
                        var media = new io.swagger.v3.oas.models.media.MediaType().schema(schema);
                        details.examples().forEach((name, value) -> media.addExamples(name, new Example().value(value)));
                        response.content(new Content().addMediaType(details.mediaType() != null ? details.mediaType() : status >= 400 && !endpoint.path().equals("/actuator/health")
                                ? "application/problem+json" : "application/json", media));
                    }
                    if (endpoint.path().startsWith("/api/v1/public/") || endpoint.path().equals("/internal/v1/survey-access/{token}")) {
                        response.addHeaderObject("Cache-Control", new Header().description("Always no-store for token-based access.").schema(new StringSchema().example("no-store")));
                    }
                    if (status == 201) response.addHeaderObject("Location", new Header().description("Relative path to the created survey.").schema(new StringSchema().example("/api/v1/surveys/507f1f77bcf86cd799439011")));
                    responses.addApiResponse(entry.getKey(), response);
                }
                operation.setResponses(responses);
            }
        };
    }

    private Schema<?> nullable(Schema<?> schema) {
        return new ComposedSchema().anyOf(List.of(schema, new Schema<>().type("null"))).description(schema.getDescription());
    }

    record Documentation(String title, String description, Map<String, Map<String, String>> schemas, List<Endpoint> endpoints) {}
    record Endpoint(String method, String path, String operationId, String summary, String description,
            String tag, Map<String, Object> requests, Map<String, ResponseDocumentation> responses) {}
    record ResponseDocumentation(String description, Map<String, Object> examples, String mediaType) {}
}
