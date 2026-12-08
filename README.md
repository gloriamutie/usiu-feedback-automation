# USIU-Africa feedback backend

**Dashboard choice: Power BI.** See the [Power BI starter and setup guide](powerbi/README.md). It uses imported API snapshots; the 15-second browser polling example applies only to a custom web dashboard.

Frontend integration: [API URLs, requests, responses, and screen flow](FRONTEND_GUIDE.md).

Two independent Java 21 / Spring Boot 4.1.2 Maven applications. Configuration uses **application.properties** in both services. The repository implements survey authoring, manual/CSV recipients, invitation emails, token validation, response validation/storage, and completion notifications. It includes a lightweight respondent form served by response-service. Analytics, authentication/authorization, and a staff management frontend remain outside scope.

## Architecture and ports

| Component | Local address | Responsibility |
| --- | --- | --- |
| ms-survey-service | http://localhost:8081 | Surveys, questions, audiences, recipient tokens, emails, internal invitation access/completion |
| ms-response-service | http://localhost:8082 | Public survey definitions, answer validation, anonymous response storage, duplicate protection, completion retry |
| MongoDB rs0 | localhost:27017 | Separate feedback_surveys and feedback_responses databases |
| Optional Mailpit | SMTP localhost:1025; http://localhost:8025 | Local email capture; no external relay configured |

Each application uses controller → service → repository with separate model, dto, mapper, exception, and config packages. Survey questions/settings are embedded; recipients are separate documents. Services exchange DTOs through RestClient HTTP calls, never by reading each other's database. Models/entities are not returned directly.

## Prerequisites

- JDK 21, Maven 3.6.3+; check `java -version` and `mvn -version`.
- Docker Engine and Compose v2.
- curl, jq, and openssl for the walkthrough.
- Ports 8081, 8082, and 27017 free; optional mail capture also uses 1025/8025.

Run Docker commands from **feedback-service-backend/**. Run Maven inside the relevant service directory; there is no root aggregator POM.

## Start MongoDB and local SMTP capture

MongoDB transactions are required for atomic answers/duplicate-ledger/outbox writes. Compose initializes single-node replica set rs0 and waits until it has a writable primary. The local advertised host localhost:27017 is intended for applications running on the host.

```bash
docker compose up -d --wait
```

For the complete email walkthrough, enable the optional development-only capture server:

```bash
docker compose --profile mail up -d --wait
docker compose ps
curl --fail http://localhost:8025/api/v1/messages
```

Mailpit captures messages locally; sending to `respondent@example.test` does not contact a real mailbox. Its browser UI is a third-party development tool, not frontend application code in this repository.

The default Mongo image is mongo:8.0. It refuses startup on this review host's Linux 7.0.0 kernel due to the [MongoDB/kernel incompatibility](https://www.mongodb.com/docs/manual/administration/production-notes/#platform-support-notes). Verification used the supported image override with MongoDB 7.0:

```bash
MONGO_IMAGE=mongo:7.0 docker compose --profile mail up -d --wait
```

Do not point an older MongoDB image at files already upgraded by a newer server. Preserve the matching image/data version or use a separate Compose project/volume. Production deployment needs an appropriately configured replica set with service-reachable advertised hosts; do not reuse the localhost topology between application containers.

Stopping keeps the database volume:

```bash
docker compose --profile mail down
```

## Configure and start both applications

There are no committed credentials or default fingerprint secrets. Generate the fingerprint key **once**, store it in a secret manager, and reuse it across instances/restarts:

```bash
openssl rand -base64 32
```

In the response-service terminal, inject that saved value (do not regenerate it each start):

```bash
export SUBMISSION_FINGERPRINT_SECRET='<your saved random secret>'
export SURVEY_SERVICE_BASE_URL=http://localhost:8081
```

In the survey-service terminal, use the local capture server:

```bash
export MAIL_HOST=localhost
export MAIL_PORT=1025
export MAIL_USERNAME=''
export MAIL_PASSWORD=''
export MAIL_FROM=feedback@example.test
export MAIL_SMTP_AUTH=false
export MAIL_SMTP_STARTTLS_ENABLE=false
export SURVEY_FRONTEND_BASE_URL=http://localhost:8082
```

Start each service in its own terminal:

```bash
cd ms-survey-service
mvn spring-boot:run
```

```bash
cd ms-response-service
mvn spring-boot:run
```

MONGODB_URI is deliberately **service-specific**. Do not export one database URI globally for both processes. Defaults select feedback_surveys and feedback_responses respectively. An existing pre-privacy-redesign response database must complete the explicit [legacy migration](PRIVACY.md) before new submissions are accepted. Missing/changed fingerprint keys fail closed with 503 on submission.

Verify readiness for the walkthrough:

```bash
curl --fail http://localhost:8081/actuator/health
curl --fail http://localhost:8082/actuator/health
```

Both should return `{"status":"UP"}`. Health checks MongoDB, but does not prove SMTP delivery, upstream survey-service availability, fingerprint-key validity, or transaction readiness. The walkthrough exercises those paths.

Alternatively build an executable JAR with `mvn package` within each service, then run `java -jar target/ms-survey-service-0.0.1-SNAPSHOT.jar` or the equivalent ms-response-service JAR.

## End-to-end curl walkthrough

Use a fresh local development database/capture inbox and the running applications above. Keep all following commands in the **same shell**, from feedback-service-backend. Tokens are bearer credentials: do not print them or enable verbose HTTP logging.

```bash
SURVEY_BASE=http://localhost:8081
RESPONSE_BASE=http://localhost:8082
TASK_DIR="$(mktemp -d)"
```

### 1. Create an anonymous survey

```bash
curl --fail-with-body -sS -X POST "$SURVEY_BASE/api/v1/surveys" \
  -H 'Content-Type: application/json' \
  -d '{
    "title":"Campus service feedback",
    "description":"Help us improve our services.",
    "department":"Student Affairs",
    "createdBy":"local-test-staff",
    "audienceSelection":"TARGETED",
    "targetSource":"MANUAL",
    "settings":{
      "anonymous":true,
      "allowMultipleResponses":false,
      "showThankYouMessage":true,
      "thankYouMessage":"Thank you for your feedback."
    },
    "questions":[
      {"text":"Overall satisfaction","type":"RATING","required":true,"order":1,"minRating":1,"maxRating":5},
      {"text":"What should we improve?","type":"TEXTAREA","required":true,"order":2}
    ]
  }' > "$TASK_DIR/survey.json"

SURVEY_ID="$(jq -er '.id' "$TASK_DIR/survey.json")"
jq '{id,status,questions}' "$TASK_DIR/survey.json"
curl --fail -sS "$SURVEY_BASE/api/v1/surveys/$SURVEY_ID"
```

Expect 201, a DRAFT status, a MongoDB survey ID, and backend UUID question IDs. Do not invent/reassign question IDs. Title/text are mandatory; RATING requires ordered min/max bounds, CHOICE requires nonblank options, and startDate must not be after endDate.

### 2. Add recipients

```bash
curl --fail-with-body -sS -X POST "$SURVEY_BASE/api/v1/surveys/$SURVEY_ID/recipients" \
  -H 'Content-Type: application/json' \
  -d '{"emails":["respondent@example.test"," RESPONDENT@EXAMPLE.TEST ",""]}'
```

Expect added=1, duplicates=1, ignoredBlank=1. Recipients start with PENDING delivery/response status. Emails are normalized to lowercase and validated before writes; repeated imports preserve existing tokens/statuses.

Optional CSV alternative/addition:

```bash
printf 'email\nrespondent@example.test\n' > "$TASK_DIR/recipients.csv"
curl --fail-with-body -sS -X POST "$SURVEY_BASE/api/v1/surveys/$SURVEY_ID/recipients/upload" \
  -F "file=@$TASK_DIR/recipients.csv;type=text/csv"
```

The multipart field is `file`, UTF-8 header exactly `email`; maximum 10,000 rows and 1 MB per file. Empty rows are ignored. Reimporting this example creates no second recipient.

### 3. Publish

```bash
curl --fail-with-body -sS -X POST "$SURVEY_BASE/api/v1/surveys/$SURVEY_ID/publish" \
  > "$TASK_DIR/published.json"
jq '{id,status}' "$TASK_DIR/published.json"
```

Expect ACTIVE because no future startDate is configured. A future start produces SCHEDULED; no automatic activation job exists yet. At least one question is required to publish. Published question IDs cannot be added/removed/regenerated, including after closure.

### 4. Send invitations and obtain the email token

```bash
curl --fail-with-body -sS -X POST "$SURVEY_BASE/api/v1/surveys/$SURVEY_ID/send"
```

Expect `{"sent":1,"failed":0,"skipped":0}`. This calls SMTP to Mailpit and records SENT/sentAt. A fresh random token is created in memory, its SHA-256 hash is saved before sending, and only the raw value in the email URL permits public access. Neither staff API responses nor MongoDB expose a recoverable raw token.

Read the most recent email from the **local capture server**, without printing the raw token:

```bash
MESSAGE_ID="$(curl --fail -sS http://localhost:8025/api/v1/messages | jq -er '.messages[0].ID')"
TOKEN="$(curl --fail -sS "http://localhost:8025/api/v1/message/$MESSAGE_ID" \
  | jq -er '.HTML | capture("/survey/(?<token>[A-Za-z0-9_-]+)").token')"
```

If using a real SMTP provider instead, take the raw token from the received `/survey/{token}` link. It cannot be retrieved from stored hashes. Open that link to complete the respondent form, or use the API calls below.

### 5. Retrieve the public survey using the token

```bash
curl --fail-with-body -sS "$RESPONSE_BASE/api/v1/public/surveys/$TOKEN" \
  > "$TASK_DIR/public-survey.json"
jq '{surveyId,title,questions,settings}' "$TASK_DIR/public-survey.json"

RATING_ID="$(jq -er '.questions[] | select(.type=="RATING") | .id' "$TASK_DIR/public-survey.json")"
COMMENT_ID="$(jq -er '.questions[] | select(.type=="TEXTAREA") | .id' "$TASK_DIR/public-survey.json")"
```

Response-service calls survey-service's internal token endpoint. Expect 200 and no recipient ID/email, token hash, or creator metadata in the public DTO. Unknown tokens return 404; inactive/out-of-window surveys 410; completed single-response invitations 409.

### 6. Submit validated answers

```bash
jq -n --arg rating "$RATING_ID" --arg comment "$COMMENT_ID" \
  '{answers:[
    {questionId:$rating,value:4},
    {questionId:$comment,value:"Improve response time"}
  ]}' > "$TASK_DIR/answers.json"

curl --fail-with-body -sS -X POST "$RESPONSE_BASE/api/v1/public/surveys/$TOKEN/responses" \
  -H 'Content-Type: application/json' \
  --data-binary "@$TASK_DIR/answers.json"
```

Expect `{"success":true,"message":"Thank you for your feedback."}`. All required questions must appear once; unknown/duplicate IDs, wrong types, invalid choices, missing values, and out-of-range ratings return 400. TEXT/TEXTAREA/SINGLE_CHOICE use strings; MULTIPLE_CHOICE uses unique configured strings; RATING uses a finite number; YES_NO uses boolean. false and 0 are supplied answers, not missing values.

Answers, a separate HMAC participation marker, and a hash-only completion notification commit in one transaction. Survey-service receives the completion callback; failure leaves a notification queued for retry without losing saved answers. A second submission to this single-response invitation must return 409:

```bash
curl -sS -o "$TASK_DIR/duplicate-error.json" -w 'HTTP %{http_code}\n' \
  -X POST "$RESPONSE_BASE/api/v1/public/surveys/$TOKEN/responses" \
  -H 'Content-Type: application/json' --data-binary "@$TASK_DIR/answers.json"
```

### 7. Verify MongoDB storage and completion

MongoDB has no HTTP query API here, so this storage-verification step uses mongosh through Docker Compose rather than pretending there is a curl endpoint for raw answers:

```bash
docker compose exec -T mongodb mongosh --quiet --eval \
  "printjson(db.getSiblingDB('feedback_responses').survey_responses.find({surveyId:'$SURVEY_ID'}).toArray())"

docker compose exec -T mongodb mongosh --quiet --eval \
  "printjson(db.getSiblingDB('feedback_surveys').survey_recipients.find({surveyId:'$SURVEY_ID'}, {email:1,deliveryStatus:1,responseStatus:1,sentAt:1,respondedAt:1}).toArray())"

docker compose exec -T mongodb mongosh --quiet --eval \
  "printjson({responses:db.getSiblingDB('feedback_responses').survey_responses.countDocuments({surveyId:'$SURVEY_ID'}), pendingCompletionNotifications:db.getSiblingDB('feedback_responses').completion_notifications.countDocuments({})})"
```

Expect one response with surveyId, typed answers, submittedAt, and no recipient identity or invitation fingerprint. The recipient should be SENT/COMPLETED with backend timestamps. The queue should be empty after successful callback; during a service outage it can contain pending notifications. Inspect these development values locally; do not export invitation/identity tables or token-bearing messages into public logs.

Optional API confirmation/closure:

```bash
curl --fail -sS "$SURVEY_BASE/api/v1/surveys/$SURVEY_ID"
curl --fail -sS -X POST "$SURVEY_BASE/api/v1/surveys/$SURVEY_ID/close"
```

## Postman collection

Import [the collection](postman/USIU-Feedback.postman_collection.json) and [Local environment](postman/Local.postman_environment.json), then select **USIU Feedback - Local**. Run folder **01 - End-to-end local workflow** in order. It captures survey/question IDs, reads the invitation token from local Mailpit, and checks validation and duplicate prevention. Manual reference folders cover all endpoints and saved examples; they include state-changing requests and are not a second sequential workflow. See [Postman setup](postman/README.md).

## Complete API inventory

All paths are relative to the service port. JSON is used except for the multipart upload. Expected business errors use ProblemDetail JSON; unhandled survey-service/framework errors can use the generic Spring Boot JSON envelope. Do not parse human detail strings as machine codes.

| Service | Method/path | Success / important errors |
| --- | --- | --- |
| Survey | POST /api/v1/surveys | 201; 400 |
| Survey | GET /api/v1/surveys | 200 array (unpaginated) |
| Survey | GET /api/v1/surveys/{surveyId} | 200; 404 |
| Survey | PUT /api/v1/surveys/{surveyId} | 200; 400/404/409 |
| Survey | DELETE /api/v1/surveys/{surveyId} | 204; 404/409 |
| Survey | POST /api/v1/surveys/{surveyId}/publish | 200; 400/404/409 |
| Survey | POST /api/v1/surveys/{surveyId}/close | 200; 404/409 |
| Survey | POST /api/v1/surveys/{surveyId}/recipients | 200 summary; 400/404/409 |
| Survey | POST /api/v1/surveys/{surveyId}/recipients/upload | 200 summary; 400/404/413/415 |
| Survey | POST /api/v1/surveys/{surveyId}/send | 200 counts, including partial failure; 404/409/503/500 |
| Survey/internal | GET /internal/v1/survey-access/{token} | 200; 404/409/410 |
| Survey/internal | POST /internal/v1/survey-access-fingerprints/{fingerprint}/completed | 204; 404 |
| Survey/internal | POST /internal/v1/recipients/{recipientId}/completed | 204; 404; legacy/compatibility callback |
| Respondent page | GET /survey/{token} (port 8082) | 200 HTML; token access errors are displayed by the page |
| Response/public | GET /api/v1/public/surveys/{token} | 200; 404/409/410/502/503 |
| Response/public | POST /api/v1/public/surveys/{token}/responses | 200; 400/404/409/410/502/503/500 |
| Both | GET /actuator/health | 200 UP; 503 DOWN |
| Both | GET /swagger-ui.html | Redirect to bundled Swagger UI |
| Both | GET /v3/api-docs; GET /v3/api-docs.yaml | 200 generated OpenAPI |

Swagger UI: http://localhost:8081/swagger-ui.html and http://localhost:8082/swagger-ui.html. Internal routes are not frontend APIs and the `/internal` prefix is not an access-control boundary. CORS is not configured; use a same-origin development proxy for separate frontend origins. See [OPENAPI.md](OPENAPI.md) for examples/schemas and frontend error handling.

## MongoDB collections and indexes

| Database / collection | Fields and indexes |
| --- | --- |
| feedback_surveys.surveys | Survey metadata, embedded questions/settings, audience metadata, timestamps; unique _id; @Version optimistic locking |
| feedback_surveys.survey_recipients | Recipient email/status/tokenHash; _id, recipient_survey_id on surveyId, unique survey_email_unique on surveyId+email, unique recipient_token_hash_unique on tokenHash |
| feedback_responses.survey_responses | Final answers/timestamp; _id, response_survey_id on surveyId; recipientId only for non-anonymous submissions |
| feedback_responses.submission_fingerprints | Unique _id=keyed HMAC, surveyId; no answer/recipient ID or timestamp |
| feedback_responses.completion_notifications | Unique random _id and token fingerprint only; deleted on acknowledgement; _id supports retry ordering |
| feedback_responses.privacy_metadata | Unique fixed _id and non-secret key check; rejects accidental fingerprint-key changes |

Indexes are created automatically at startup/first collection use; verify installed names in a development shell:

```bash
docker compose exec -T mongodb mongosh --quiet --eval \
  "printjson(db.getSiblingDB('feedback_surveys').survey_recipients.getIndexes()); printjson(db.getSiblingDB('feedback_responses').survey_responses.getIndexes())"
```

Email normalization is application-enforced; direct database writes must not bypass it. No extra question/answer collection, TTL for response history, or analytics collections exist. MongoDB's admin/config/local databases are infrastructure, not application data.

## Environment variables

| Variable | Service | Default / meaning |
| --- | --- | --- |
| MONGODB_URI | Each separately | Survey: mongodb://localhost:27017/feedback_surveys; response: mongodb://localhost:27017/feedback_responses?replicaSet=rs0 |
| MAIL_HOST | Survey | localhost |
| MAIL_PORT | Survey | 1025 |
| MAIL_USERNAME / MAIL_PASSWORD | Survey | empty; inject provider credentials externally |
| MAIL_FROM | Survey | empty; must be valid before sending |
| MAIL_SMTP_AUTH | Survey | false; enable for an authenticated provider |
| MAIL_SMTP_STARTTLS_ENABLE | Survey | false; enable according to provider requirements |
| SURVEY_FRONTEND_BASE_URL | Survey | http://localhost:8082; append /survey/{token} |
| SURVEY_SERVICE_BASE_URL | Response | http://localhost:8081 |
| SUBMISSION_FINGERPRINT_SECRET | Response | no default; stable secret of at least 32 random bytes |
| COMPLETION_RETRY_ENABLED | Response | true |
| COMPLETION_RETRY_DELAY_MS | Response | 30000; retry interval in milliseconds |
| MONGO_IMAGE | Compose | mongo:8.0; review host used mongo:7.0 |
| MAILPIT_IMAGE | Compose mail profile | axllent/mailpit:v1.27.4 |
| TEST_MONGODB_URI | Tests only | unset; bare Mongo server URI (no database/query) enables live integration tests |

Standard Spring Boot environment overrides such as SERVER_PORT/SERVER_ADDRESS are also supported. The documented service ports are 8081/8082. Secret files and .env are ignored by Git; Compose `.env` substitution alone does not inject application variables into separately started Java processes. Keep credentials out of source, shell history, logs, and example data.

## Anonymous privacy and duplicate safety

Anonymous final answer documents contain only id, surveyId, answers, and submittedAt (plus optional static Mongo type metadata). No email, recipientId, token/hash, participation marker, or notification reference is stored with those answers. A separate keyed ledger prevents duplicates across concurrent requests and token rotation. Markers are also retained for multiple-response invitations so later disabling multiple responses preserves prior participation knowledge.

The temporary hash-only outbox lets response-service notify completion without persisting recipient identity. It is deleted on acknowledgement. The marker/answer/outbox transaction rolls back together on failure; changing or losing the fingerprint key fails closed. Pending callbacks can be retried idempotently without saving another response.

This removes the direct permanent identity-to-answer link, not all correlation. Survey-service knows participation; timestamps, small audiences, identifying free text, pending notifications, database history, and privileged observation can still identify respondents. Non-anonymous responses may retain recipientId. See [PRIVACY.md](PRIVACY.md) for trade-offs, key management, and the explicit dry-run-first legacy migration. No existing user application data is migrated automatically.

## Testing and verification

Within each service:

```bash
mvn clean test
```

This runs unit, MVC, RestClient contract, application-context, and Swagger tests. Live Mongo tests are conditional; enable them against a transaction-capable replica set:

```bash
TEST_MONGODB_URI=mongodb://127.0.0.1:27017 mvn clean test
```

Live tests use randomly named databases and drop only those test databases. They verify native BSON answer types, anonymous field exclusion, atomic rollback, concurrent duplicates, token rotation, policy changes, migration, and real HTTP transport to a local stub. No test sends external mail. JUnit 5 is intentionally pinned; Boot 4's SpringExtension requires JUnit 6, so context/MVC tests bootstrap directly.

The engineering review ran both clean-test suites with MongoDB enabled, then started the executable applications on ports 8081/8082 against Compose MongoDB and exercised actual HTTP/SMTP-capture flows. Results and residual findings are in [ENGINEERING_REVIEW.md](ENGINEERING_REVIEW.md). The full source tree is [REPOSITORY_TREE.txt](REPOSITORY_TREE.txt).

## Repository layout

```text
feedback-service-backend/
├── README.md
├── ENGINEERING_REVIEW.md
├── REPOSITORY_TREE.txt
├── RESPONDENT_FORM.md
├── OPENAPI.md / SURVEY_API.md / RECIPIENT_API.md
├── INVITATION_EMAILS.md / RESPONSE_API.md / PRIVACY.md
├── postman/ (collection, Local environment, sample CSV, usage guide)
├── docker-compose.yml
├── ms-survey-service/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/usiu/feedback/survey/
│       │   ├── SurveyServiceApplication.java
│       │   ├── controller/  (surveys, recipients, send, internal access/completion)
│       │   ├── service/     (lifecycle, CSV, tokens, email, access/completion)
│       │   ├── repository/  (surveys, recipients, atomic delivery claims)
│       │   ├── model/ / dto/ / mapper/ / exception/ / config/
│       ├── main/resources/
│       │   ├── application.properties
│       │   ├── openapi/documentation.json
│       │   └── templates/survey-invitation.html
│       └── test/ (unit, controller, mapping/index, docs, live Mongo tests)
└── ms-response-service/
    ├── pom.xml
    └── src/
        ├── main/java/com/usiu/feedback/response/
        │   ├── ResponseServiceApplication.java
        │   ├── controller/  (public survey retrieval/submission)
        │   ├── service/     (RestClient, validation, transaction store, HMAC, retries/migration)
        │   ├── repository/  (answers and temporary notifications)
        │   ├── model/ / dto/ / mapper/ / exception/ / config/
        ├── main/resources/
        │   ├── application.properties
        │   └── openapi/documentation.json
        └── test/ (unit, MVC, RestClient, docs, live Mongo/HTTP tests)
```

## Known MVP limitations

- Local/development scope: no authentication/authorization, TLS termination, CORS policy, rate limiting, or internal-route enforcement. Do not expose the stack directly to an untrusted network.
- ALL is an audience label; directory expansion and SCHOOL/DEPARTMENT/PROGRAM imports are unimplemented. Only MANUAL/CSV are supported.
- No automatic scheduled activation/closure or archive/reopen endpoint. ACTIVE status and configured dates are checked on access/send.
- Published question IDs are fixed, but wording/options/settings may change. There is no immutable published version/snapshot spanning GET and submission.
- Sending is synchronous and sequential; large audiences can exceed an HTTP client's timeout. FAILED recipients are not automatically resent. Interrupted invitation claims require reconciliation; SMTP and MongoDB cannot guarantee exactly-once mail.
- Retry batches select up to 100 UUID-ordered notifications; permanent failures can starve later entries. No dead-letter/admin retry interface exists.
- Single-response duplication is protected atomically. Multiple-response requests intentionally permit repeats and have no client idempotency key.
- Validation and answer storage are not one distributed transaction with survey-service. A survey may close/change between validation and commit.
- Survey listing is unpaginated; batch writes may partially complete on infrastructure failure. Survey deletion does not cascade across databases; recipient/orphan/retention cleanup is not automated.
- No automatic key rotation or legacy-data migration. The legacy schema guard scans for old markers on submission; plan a versioned readiness check for larger datasets.
- Health does not check every application precondition. Logs provide safe counts/warnings, but no alerting/dashboard or audited retry administration.
- Anonymous privacy remains susceptible to timing/free-text/privileged database correlation; historical backups/oplogs require a retention policy.

## Recommended engineering next steps

1. Add CI using JDK 21 and a disposable replica set with TEST_MONGODB_URI enabled, and retain build/test artifacts.
2. Plan immutable survey versions and state-transition scheduling before relying on scheduled dates or long-lived respondent forms.
3. Add bounded background delivery/retry, claim recovery, backoff/dead-letter handling, and operational alerts that exclude identities and answer contents.
4. Define retention/deletion rules across both services and rehearse privacy migration/key-backup recovery on copies of data.
5. Add pagination, request/body limits and load/timeout tests for realistic class/university audience sizes.
6. Deploy behind restricted network routing and TLS; review access controls as a separately scoped future task. Authentication and staff frontend development remain deferred. Per-survey dashboard reporting APIs are available; cross-survey analytics are outside the current scope.

## Respondent form

Response-service serves the browser form at `http://localhost:8082/survey/{token}`. It uses the same-origin public APIs, supports every question type, preserves JSON number/boolean/array values, prevents double-click submissions, and displays invalid/closed/already-completed links and service errors. No separate frontend build or Node server is required.

Restart both services after updating the code. If survey-service’s run configuration already sets SURVEY_FRONTEND_BASE_URL to localhost:3000, change it to `http://localhost:8082`; environment overrides take precedence over the new default. Create/send a new invitation or open an existing raw token at the new base URL. Postman remains useful but is no longer required for respondents to fill in a form. See [RESPONDENT_FORM.md](RESPONDENT_FORM.md).

## Per-survey dashboard reporting

[Reporting and live dashboard integration](REPORTING.md) documents the three implemented report APIs, JSON responses, anonymous thresholds, environment variables, and polling code. Dashboards refresh every 15 seconds by default; authentication remains deferred.
