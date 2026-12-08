# Interactive API documentation

Start MongoDB and both services using the [README](README.md). Each service serves its own generated OpenAPI specification and bundled Swagger UI:

| Service | Swagger UI | OpenAPI JSON | OpenAPI YAML |
| --- | --- | --- | --- |
| Survey | http://localhost:8081/swagger-ui.html | http://localhost:8081/v3/api-docs | http://localhost:8081/v3/api-docs.yaml |
| Response | http://localhost:8082/swagger-ui.html | http://localhost:8082/v3/api-docs | http://localhost:8082/v3/api-docs.yaml |

The `.html` entry redirects to `/swagger-ui/index.html`; this is expected. Swagger UI includes request/response schemas, named examples, descriptions, error status codes, and validation examples. Use **Try it out** on a development instance with your own IDs/tokens. Actions such as delete, publish, send, and submit make real changes; examples are synthetic and are not preloaded database records.

## Staff-facing integration

Use survey-service port 8081:

1. POST `/api/v1/surveys` to create a draft. Save the returned survey ID and question UUIDs. Creation requires a title; questions may be added before publication.
2. Edit with PUT `/api/v1/surveys/{surveyId}`. This is replacement, not PATCH; retain existing question IDs. Once published the entire ID set must remain unchanged, even after closing.
3. Import email addresses through `/recipients`, or send a UTF-8 CSV via multipart field `file` to `/recipients/upload`. Swagger displays the file chooser. The column header is exactly `email`; examples and limits are in the operation description.
4. POST `/publish`, then `/send` when the survey is ACTIVE and inside its configured date window. Sending is separate from publication. Show sent/failed/skipped counts because partial mail failure still returns 200. No raw recipient tokens are returned to the staff frontend.
5. POST `/close` to end participation. A future start produces SCHEDULED on publication, but automatic activation remains unimplemented.

Tags labeled **Internal service contracts** document service-to-service calls; the frontend uses the public response APIs instead. The `/internal` path is not an authentication mechanism; authentication/authorization remain outside the current implementation.

## Respondent integration

Use response-service port 8082:

1. Extract the raw token from the email's `/survey/{token}` URL. Pass it unchanged; do not hash it or generate question IDs in the browser.
2. GET `/api/v1/public/surveys/{token}` and render the returned question definitions/settings. The public DTO contains no recipient ID/email or token hash.
3. POST `/api/v1/public/surveys/{token}/responses` with an `answers` array using those question IDs. The **allQuestionTypes** request example shows valid values for all six question types. The answer schema explicitly supports string, number, boolean, and string array.
4. Display the returned success message. Successful storage returns 200 even if the internal completion notification needs a background retry. Prevent repeated clicks while awaiting a result; repeated requests are legitimate distinct submissions when allowMultipleResponses=true.

Default frontend integration needs a same-origin development proxy or separately configured CORS. Swagger UI itself runs on the API origin and requires no cross-origin workaround.

## Errors and validation

For expected validation/access/storage errors, read the HTTP status and human-readable ProblemDetail `detail`. Do not parse detail text as a stable machine error code. Each operation documents its actual applicable statuses and examples:

- 400: malformed input or domain validation; show field/value guidance and let the user correct it.
- 404: survey/invitation/recipient not found, depending on the route.
- 409: already submitted, immutable published IDs, or invalid lifecycle/concurrent operation. A respondent's completed invitation should show an already-submitted state.
- 410: invitation's survey is inactive or outside its response period.
- 413/415: oversized CSV or incorrect upload content type.
- 502/503: malformed upstream definition or unavailable/configuration/storage dependency. Preserve the form and show a service error. Avoid automatic repeated submissions for multiple-response surveys after ambiguous network failures.
- 500: unexpected failure; error representation is documented per operation. Some unhandled survey-service/framework errors use the Spring Boot JSON error envelope rather than ProblemDetail.

Token-based success/errors use Cache-Control: no-store. Treat tokens as bearer values and keep them out of logging/telemetry. Anonymous answer storage, transaction prerequisites, and the stable fingerprint key are described in [PRIVACY.md](PRIVACY.md).

## Export for frontend tools

With the services running:

```bash
curl --fail http://localhost:8081/v3/api-docs -o survey-openapi.json
curl --fail http://localhost:8082/v3/api-docs -o response-openapi.json
```

These JSON files can be imported into API clients or OpenAPI-compatible client generators. They contain synthetic examples, not live recipient records.

## Keeping documentation current

Springdoc derives endpoint signatures, DTO schemas, enums, and Jakarta validation constraints from the applications. Each service's `src/main/resources/openapi/documentation.json` supplies the frontend-facing operation descriptions, examples, and applicable status codes; OpenApiConfiguration applies those details without replacing the generated success DTO schemas. Null unions and polymorphic answer schemas match the actual JSON contract.

When changing a route or DTO behavior, update its documentation entry. OpenApiDocumentationTest starts the real application on an ephemeral port, validates Swagger UI/spec availability, checks coverage of every operation and its examples/statuses, and checks important inferred schemas. These checks do not require MongoDB; they disable index creation/retry workers and make no business API calls. Standard `mvn test` runs them; live database tests still require TEST_MONGODB_URI.

Both services use [Springdoc's Spring Boot 4-compatible WebMVC UI starter](https://springdoc.org/getting-started.html), version 3.2.0. No separate Swagger server or frontend build is needed.
