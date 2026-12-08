# Public survey responses

Response-service runs on port 8082 and owns the `feedback_responses` database. It uses Spring RestClient to obtain survey definitions and validate tokens over HTTP; it never queries survey-service's database directly. No Spring Cloud/OpenFeign dependencies were added.

## Configuration

| Environment variable | Default | Purpose |
| --- | --- | --- |
| SURVEY_SERVICE_BASE_URL | http://localhost:8081 | Survey-service base URL |
| MONGODB_URI | mongodb://localhost:27017/feedback_responses?replicaSet=rs0 | Response-service database |
| SUBMISSION_FINGERPRINT_SECRET | no default | Stable secret of at least 32 random bytes for keyed duplicate fingerprints |
| COMPLETION_RETRY_ENABLED | true | Enable background completion notification retries |
| COMPLETION_RETRY_DELAY_MS | 30000 | Delay between retry batches in milliseconds |

RestClient uses three-second connection and five-second read timeouts. Start MongoDB, survey-service, and response-service using the root README instructions. MongoDB must be available on startup to create indexes.

## Retrieve a public survey

```bash
curl http://localhost:8082/api/v1/public/surveys/INVITATION_TOKEN
```

Response-service calls `GET /internal/v1/survey-access/{token}` on survey-service. The 200 public DTO contains surveyId, title, description, questions, and settings. It excludes recipientId, email, tokens/hashes, creator metadata, and persistence fields. Question IDs come from the survey definition unchanged.

Invalid tokens return 404, unavailable surveys 410, and completed single-response invitations 409. Upstream connection/server failures return 503. Empty or structurally incomplete upstream definitions return 502. Upstream error bodies and token-bearing URLs are not propagated.

## Submit responses

```bash
curl -X POST http://localhost:8082/api/v1/public/surveys/INVITATION_TOKEN/responses \
  -H 'Content-Type: application/json' \
  -d '{"answers":[
    {"questionId":"rating-question-uuid","value":4},
    {"questionId":"choice-question-uuid","value":"ICT Support"},
    {"questionId":"text-question-uuid","value":"Improve response time"}
  ]}'
```

Every submission obtains a fresh survey definition through token validation. Supplied IDs must match that survey, and the full set of required questions must be answered.

| Type | Accepted value |
| --- | --- |
| TEXT / TEXTAREA | String; nonblank when required |
| SINGLE_CHOICE | String matching one configured option |
| MULTIPLE_CHOICE | List of configured option strings; nonempty when required; no repeated options |
| RATING | Finite Number within minRating/maxRating inclusive; fractional values are allowed |
| YES_NO | Boolean, including false |

Unknown question IDs, duplicate answers for a question, null values, wrong types, invalid options, and missing required answers return 400. Optional questions may be omitted. Optional text may be empty, and optional multiple-choice answers may be an empty list. Objects/nested values are not accepted as answers. The request must contain an answers array; it may be empty only when no required question is missing.

After durable storage, the service attempts the recipient-completion callback. The frontend receives 200:

```json
{"success":true,"message":"Thank you for your feedback."}
```

A nonblank custom thank-you message is returned when showThankYouMessage is true; otherwise the default above is used. Persistence entities and internal notification state are never returned.

Public success and error responses use Cache-Control: no-store. Errors use ProblemDetail and a fixed `/api/v1/public/surveys` instance URI without the bearer token. Database failures return 503; unexpected errors return a generic 500.

## Privacy, persistence, and duplicate prevention

Anonymous `survey_responses` documents retain id, surveyId, embedded answers, and backend-managed UTC submittedAt, with no recipient identity or fingerprint. Non-anonymous submissions may retain recipientId. No email or raw invitation token is copied into response-service. Native BSON strings, numbers, booleans, and string arrays preserve answer types.

Duplicate prevention lives in a separate `submission_fingerprints` ledger. Its unique HMAC-SHA-256 ID derives from the survey/recipient tuple using SUBMISSION_FINGERPRINT_SECRET; it contains no recipient ID, response ID, or timestamps. Access-token reissue does not bypass the stable invitation fingerprint. Multiple-response submissions also mark participation, preserving rejection when a survey subsequently switches to single-response. Ledger, answer, and hash-only completion notification inserts commit atomically in a MongoDB transaction.

MongoDB must support transactions (replica set/sharded deployment). The Compose setup uses single-node rs0. Missing/wrong fingerprint secrets, legacy records requiring migration, or transaction/storage failures fail closed with 503. Concurrent single-response duplicates return 409. Multiple-response submissions intentionally permit separate requests; client idempotency keys remain outside scope.

See [privacy design and migration](PRIVACY.md) for the correlation limits, stable-key configuration, and explicit legacy-data migration. Anonymous answer records have no pointer to either the ledger or the temporary queue.

## Completion callback and retry design

Normal callbacks now use `POST /internal/v1/survey-access-fingerprints/{fingerprint}/completed`, where fingerprint is SHA-256 of the submitted raw access token. Survey-service resolves the recipient itself, so response-service's durable queue needs no recipient ID. The original `POST /internal/v1/recipients/{recipientId}/completed` remains available for compatibility and legacy migration.

The completion update is idempotent: it sets responseStatus=COMPLETED and respondedAt only on first completion; an existing completed recipient still returns 204 without changing that first timestamp. Unknown fingerprints/recipients return 404. Completion does not reject already accepted answers merely because the survey has since closed.

`completion_notifications` stores only a random notification UUID and token fingerprint, never a survey/response/recipient ID or answers. Response-service sends a callback after the database transaction commits, and deletes the notification after acknowledgement. A failed callback or delete leaves it available for retry; the frontend still receives success because its answers are saved. The retry worker attempts up to 100 notifications every 30 seconds in UUID order. Repeated callbacks are safe. Persistent failures can delay other entries and require reconciliation; fingerprints invalidated by later token rotation cannot be resolved without operational action.

No distributed transaction spans the services' HTTP boundary, and survey settings can change after validation. Internal routes still follow the existing deferred-authentication scope.

## Tests

In each service, `mvn test` runs unit/controller/client tests without a database. Live integration tests are enabled when TEST_MONGODB_URI is set to a server URI **without a database or query string**:

```bash
cd ms-response-service
TEST_MONGODB_URI=mongodb://localhost:27017 mvn test
```

```bash
cd ms-survey-service
TEST_MONGODB_URI=mongodb://localhost:27017 mvn test
```

Live tests require a transaction-capable replica set and create a randomly named `feedback_response_it_*` or `feedback_survey_it_*` database and drop only that database afterwards. Response integration tests use real MongoDB repositories/indexes, actual RestClient HTTP connections to a local survey-service stub, and the real MVC/controller/service stack. They verify value persistence, public DTO privacy, concurrent single-response duplicates, separate fingerprint uniqueness, anonymous BSON privacy, and multiple responses, callback retry, and upstream error mapping. Survey integration tests verify real token lookup, completion updates, idempotent timestamps, and access restrictions after completion.

Validation, callback ordering, failure handling, HTTP client contracts, and completion retry workers also have unit tests. JavaMailSender is never used by response-service tests.

During implementation, live tests passed against a disposable MongoDB 7.0 server. MongoDB 8.0 refused startup on this host kernel; see [MongoDB platform notes](https://www.mongodb.com/docs/manual/administration/production-notes/#platform-support-notes). The Compose default stays MongoDB 8.0 with replica-set mode; MONGO_IMAGE can override it for compatible local environments, for example `MONGO_IMAGE=mongo:7.0 docker compose up -d --wait`.
