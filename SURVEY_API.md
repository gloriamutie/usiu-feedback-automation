# Survey API

Base URL: `http://localhost:8081/api/v1/surveys`. Start MongoDB and ms-survey-service as described in the [README](README.md). Requests and responses use JSON. Authentication and authorization are not implemented; `createdBy` is currently caller-supplied metadata, not a verified identity.

| Method | Path | Success |
| --- | --- | --- |
| POST | `/api/v1/surveys` | 201 with survey DTO and Location header |
| GET | `/api/v1/surveys` | 200 with array of survey DTOs |
| GET | `/api/v1/surveys/{surveyId}` | 200 with survey DTO |
| PUT | `/api/v1/surveys/{surveyId}` | 200 with updated survey DTO |
| DELETE | `/api/v1/surveys/{surveyId}` | 204 with no body |
| POST | `/api/v1/surveys/{surveyId}/publish` | 200 with published survey DTO |
| POST | `/api/v1/surveys/{surveyId}/close` | 200 with closed survey DTO |
| POST | `/api/v1/surveys/{surveyId}/send` | 200 with invitation batch counts |

## Create a draft

```bash
curl -i -X POST http://localhost:8081/api/v1/surveys \
  -H 'Content-Type: application/json' \
  -d '{
    "title": "Course feedback",
    "description": "Share your experience this semester",
    "department": "Computing",
    "createdBy": "lecturer-123",
    "questions": [
      {"text": "How was the course?", "type": "TEXTAREA", "required": true, "order": 1},
      {"text": "Rate the course", "type": "RATING", "required": true, "order": 2, "minRating": 1, "maxRating": 5},
      {"text": "Preferred format", "type": "SINGLE_CHOICE", "required": false, "order": 3, "options": ["Online", "In person"]}
    ],
    "settings": {
      "anonymous": true,
      "allowMultipleResponses": false,
      "showThankYouMessage": true,
      "thankYouMessage": "Thank you for your feedback"
    },
    "startDate": null,
    "endDate": null
  }'
```

The response includes a MongoDB-generated survey ID, UUID question IDs, DRAFT status, and server-managed `createdAt` and `updatedAt` UTC timestamps. Persistence entities and their optimistic locking version are not exposed. All six question types are supported: TEXT, TEXTAREA, SINGLE_CHOICE, MULTIPLE_CHOICE, RATING, YES_NO. Questions and settings are stored within the `surveys` MongoDB document, with no separate question collection or DBRefs.

## Updates and validation

PUT replaces editable survey content. Send the full title, description, department, questions, settings, and optional dates. Omitted questions become an empty list; omitted settings reset to all flags false and a null message. `createdBy` is accepted on creation only and is preserved on update. Status, survey ID, and timestamps are controlled by the backend.

- Title and question text must be nonblank; question type is mandatory.
- A draft may have no questions, but publication requires at least one.
- Dates use ISO-8601 instants such as `2026-12-01T09:00:00Z`; startDate must not be after endDate. Either date may be omitted.
- RATING requires both integer bounds with minRating strictly less than maxRating.
- SINGLE_CHOICE and MULTIPLE_CHOICE require a nonempty list of nonblank options.
- On creation, omit question IDs (or send null). Client-generated IDs are rejected.
- On draft update, retain returned IDs for existing questions. Omit IDs only for new questions; removed questions are deleted. Duplicate and unknown IDs are rejected.
- After publication, every update must preserve exactly the existing question ID set. IDs cannot be omitted, regenerated, added, or removed, including after closure. Question wording and ordering may still be edited. Published question types, options, and rating bounds are immutable to preserve reporting meaning. Reordering does not regenerate IDs.

## Audience configuration

Survey POST/PUT requests also accept `audienceSelection` (`ALL` or `TARGETED`, default `TARGETED`) and `targetSource` (`MANUAL` or `CSV`, default `MANUAL`). These fields are returned in survey DTOs and persisted on the survey; recipient documents remain separate. Existing surveys without these fields use the same defaults. SCHOOL, DEPARTMENT, and PROGRAM exist as enum values but are rejected as unimplemented target sources. See [Recipient API](RECIPIENT_API.md) for imports and audience semantics.

## Lifecycle

New surveys are DRAFT. Only DRAFT may be published. Publication produces SCHEDULED when startDate is in the future, otherwise ACTIVE; an endDate at or before the current time prevents publication. Only ACTIVE or SCHEDULED may be closed, producing CLOSED. Repeated or invalid transitions return 409. Updates cannot set status or return a survey to DRAFT, so published question ID protection persists.

ARCHIVED is a supported persisted status, but no archive endpoint is implemented. Automatic activation/closure at startDate/endDate is not implemented; SCHEDULED surveys remain scheduled until future scheduling functionality is added or the survey is explicitly closed. Publication does not automatically send emails. Use the separate [invitation send endpoint](INVITATION_EMAILS.md) for ACTIVE surveys.

DELETE permanently removes the survey document in any status. It returns 404 when the survey does not exist.

## Errors

Errors return `application/problem+json` with standard `type`, `title`, `status`, and `detail` fields (and an instance URI when provided by MVC).

- 400: invalid input, malformed JSON/enums/dates, unknown/duplicate question IDs, missing publish questions, or expired publication dates.
- 404: survey does not exist.
- 409: invalid lifecycle transition, published question ID set changes, or optimistic locking conflict. Retrieve current state and retry after a concurrent write conflict.

MongoDB optimistic locking protects read-modify-save operations, including races between a draft edit and publication. Tests cover these conflict responses, service behavior, DTO mapping, and MVC validation using a mocked repository; they do not test live MongoDB persistence.

## Internal invitation access

`GET /internal/v1/survey-access/{token}` validates an invitation for response-service. It hashes the supplied raw token with SHA-256, queries the unique tokenHash index in survey_recipients, and loads that recipient's survey. The token is used exactly as supplied, without trimming or case conversion.

A successful 200 response contains only this DTO:

```json
{
  "surveyId": "survey-id",
  "recipientId": "recipient-id",
  "title": "Course feedback",
  "description": "Share your experience",
  "questions": [
    {
      "id": "backend-generated-question-uuid",
      "text": "How was the course?",
      "type": "TEXT",
      "required": true,
      "order": 1,
      "options": [],
      "minRating": null,
      "maxRating": null
    }
  ],
  "settings": {
    "anonymous": true,
    "allowMultipleResponses": false,
    "showThankYouMessage": true,
    "thankYouMessage": "Thank you for your feedback."
  }
}
```

Recipient email, raw token, tokenHash, createdBy, audience metadata, delivery state, MongoDB version, and other internal fields are excluded.

| Condition | HTTP status |
| --- | --- |
| Unknown token or associated survey no longer exists | 404 |
| Survey is not ACTIVE (including DRAFT/SCHEDULED/CLOSED/ARCHIVED) | 410 |
| Current time is before startDate, or at/after endDate | 410 |
| ResponseStatus is COMPLETED and allowMultipleResponses is false | 409 |
| Valid active invitation, including COMPLETED when multiple responses are allowed | 200 |

Start is inclusive, end is exclusive; absent bounds do not restrict access. Time comes from the backend UTC Clock. Survey availability is checked before the completed-response rule. DeliveryStatus is not an eligibility restriction: access is based on possession of the matching token, the survey's availability, and its response policy. Lookup does not mark a response completed or modify the recipient. A missing legacy settings object defaults to the existing single-response/false-flags policy.

Successful and access-error responses include Cache-Control: no-store. Errors use ProblemDetail with a fixed `/internal/v1/survey-access` instance URI so the bearer token is not echoed in the error payload. The application does not deliberately log the token; deployment access logs/traces must also avoid recording this sensitive URL.

This is an internal route on survey-service port 8081. Authentication/authorization remain deferred as requested; the `/internal` prefix alone does not enforce network access restrictions. Response-service uses this contract for public retrieval and submission; see [Response API](RESPONSE_API.md). Response-service enforces single-response uniqueness through a separate HMAC ledger and normally notifies this service through POST /internal/v1/survey-access-fingerprints/{fingerprint}/completed, so anonymous answer documents need no recipient ID. The original recipient-ID completion route remains for compatibility. Access checks do not reserve a submission across the two services.
