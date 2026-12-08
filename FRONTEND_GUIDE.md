# Frontend integration guide

**Dashboard choice: Power BI.** See the [Power BI starter and setup guide](powerbi/README.md). It uses imported API snapshots; the 15-second browser polling example applies only to a custom web dashboard.

This guide describes the implemented APIs for the staff survey-management interface and the respondent form. Example IDs and tokens are placeholders: use the values returned by the backend.

## 1. Connection details

| Purpose | Local base URL |
| --- | --- |
| Staff survey management | `http://localhost:8081` |
| Respondent APIs and existing browser form | `http://localhost:8082` |
| Survey-service Swagger UI | `http://localhost:8081/swagger-ui.html` |
| Response-service Swagger UI | `http://localhost:8082/swagger-ui.html` |

Use `Content-Type: application/json` for JSON request bodies. GET requests and bodyless POST requests need no JSON body. CSV upload uses `multipart/form-data`.

Authentication is not implemented, so these examples require no Authorization header. `createdBy` is currently metadata supplied by the caller, not a verified user identity. Never call `/internal/v1/...` from the frontend; those routes are for communication between backend services.

A frontend hosted on a different origin needs a development proxy or a backend CORS configuration before browser requests will work. The repository currently has no explicit CORS configuration. Different ports are different origins. The existing respondent form works on the same origin as response-service. For production, replace localhost URLs with deployed API URLs; localhost in a user's browser refers to their own computer.

## 2. Suggested screen flow

Staff: create draft → edit questions/settings → add recipients manually or by CSV → publish → send invitations → close when finished.

Respondent: open invitation link → load survey definition → render questions → submit answers → show the returned thank-you message.

Publishing and sending are separate actions. Per-survey reporting is available through the dashboard APIs in [Reporting guide](REPORTING.md). A response-listing endpoint, recipient-listing endpoint, and staff login API are not implemented.

## 3. Create a survey

**POST `http://localhost:8081/api/v1/surveys`**

Creates a DRAFT survey. Save the returned `id` as `surveyId` and retain the question IDs for later editing.

Sample request:

```json
{
  "title": "ICT Services Feedback",
  "description": "Tell us about your experience with ICT support.",
  "department": "ICT",
  "audienceSelection": "TARGETED",
  "targetSource": "MANUAL",
  "createdBy": "staff-123",
  "startDate": null,
  "endDate": null,
  "settings": {
    "anonymous": true,
    "allowMultipleResponses": false,
    "showThankYouMessage": true,
    "thankYouMessage": "Thank you for your feedback."
  },
  "questions": [
    {
      "text": "How would you rate ICT support?",
      "type": "RATING",
      "required": true,
      "order": 1,
      "options": [],
      "minRating": 1,
      "maxRating": 5
    },
    {
      "text": "What should we improve?",
      "type": "TEXTAREA",
      "required": false,
      "order": 2,
      "options": [],
      "minRating": null,
      "maxRating": null
    }
  ]
}
```

Sample response — **201 Created**, with a Location header pointing to the new survey:

```json
{
  "id": "6af19223fe5ed42e1bcec898",
  "title": "ICT Services Feedback",
  "description": "Tell us about your experience with ICT support.",
  "department": "ICT",
  "status": "DRAFT",
  "questions": [
    {
      "id": "f3427c35-d754-4e32-a751-c4c54885d8c1",
      "text": "How would you rate ICT support?",
      "type": "RATING",
      "required": true,
      "order": 1,
      "options": [],
      "minRating": 1,
      "maxRating": 5
    },
    {
      "id": "fdcccb30-fc9d-4f1d-972e-781f6480f6af",
      "text": "What should we improve?",
      "type": "TEXTAREA",
      "required": false,
      "order": 2,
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
  },
  "startDate": null,
  "endDate": null,
  "createdBy": "staff-123",
  "createdAt": "2026-11-23T09:00:00Z",
  "updatedAt": "2026-11-23T09:00:00Z",
  "audienceSelection": "TARGETED",
  "targetSource": "MANUAL"
}
```

The backend generates survey/question IDs, status, and timestamps. Omit question IDs when creating a survey. Title and question text must be nonblank. A draft can have zero questions, but publishing requires at least one.

Dates are ISO-8601 instants, for example `2026-12-01T09:00:00Z`. Convert local date/time selections to UTC before sending. Start must not be after end.

Audience selection accepts `ALL` or `TARGETED`. Both currently require importing actual email addresses; ALL does not fetch a university directory. Target sources implemented are `MANUAL` and `CSV`. Do not offer SCHOOL, DEPARTMENT, or PROGRAM as usable sources yet.

## 4. List and retrieve surveys

**GET `http://localhost:8081/api/v1/surveys`**

No request body. Returns **200 OK** with an array of complete survey objects in the shape shown above. An empty list returns:

```json
[]
```

A populated response is `[surveyObject, ...]`; there is no pagination wrapper or implemented filtering contract.

**GET `http://localhost:8081/api/v1/surveys/{surveyId}`**

Example: `http://localhost:8081/api/v1/surveys/6af19223fe5ed42e1bcec898`.

No request body. Returns **200 OK** with one complete survey object, using the same response shape as creation. Returns **404** if it does not exist. Use this endpoint to populate an edit screen or refresh after a write conflict.

## 5. Update a survey

**PUT `http://localhost:8081/api/v1/surveys/{surveyId}`**

Replaces editable survey content. This is a full update: send all editable fields, not only the changed field.

Sample request:

```json
{
  "title": "ICT Services Feedback — Semester 1",
  "description": "Tell us about your experience with ICT support.",
  "department": "ICT",
  "audienceSelection": "TARGETED",
  "targetSource": "MANUAL",
  "startDate": null,
  "endDate": null,
  "settings": {
    "anonymous": true,
    "allowMultipleResponses": false,
    "showThankYouMessage": true,
    "thankYouMessage": "Thank you for your feedback."
  },
  "questions": [
    {
      "id": "f3427c35-d754-4e32-a751-c4c54885d8c1",
      "text": "How would you rate ICT support?",
      "type": "RATING",
      "required": true,
      "order": 1,
      "options": [],
      "minRating": 1,
      "maxRating": 5
    },
    {
      "id": "fdcccb30-fc9d-4f1d-972e-781f6480f6af",
      "text": "What should we improve?",
      "type": "TEXTAREA",
      "required": false,
      "order": 2,
      "options": [],
      "minRating": null,
      "maxRating": null
    }
  ]
}
```

Response — **200 OK**: the complete survey object from section 3 with the revised title and a refreshed `updatedAt`. ID, creation metadata, and lifecycle status remain backend-managed.

Keep existing question IDs. In a draft, omit the ID only for a newly added question; omitting an existing question removes it. Once published, the exact question ID set must be preserved, including after closure. Do not regenerate IDs when reordering questions. Omitted questions reset to an empty list; omitted settings reset their flags. `createdBy` cannot be changed by this endpoint.

## 6. Add recipients manually

**POST `http://localhost:8081/api/v1/surveys/{surveyId}/recipients`**

Associates email addresses with the survey. It does not send email.

Sample request:

```json
{
  "emails": [
    "student1@usiu.ac.ke",
    "student1@usiu.ac.ke",
    ""
  ]
}
```

Sample response — **200 OK** for a survey without this recipient:

```json
{
  "added": 1,
  "duplicates": 1,
  "ignoredBlank": 1,
  "recipients": [
    {
      "id": "6af19223fe5ed42e1bcec899",
      "surveyId": "6af19223fe5ed42e1bcec898",
      "email": "student1@usiu.ac.ke",
      "deliveryStatus": "PENDING",
      "responseStatus": "PENDING",
      "sentAt": null,
      "respondedAt": null,
      "createdAt": "2026-11-23T09:01:00Z"
    }
  ]
}
```

Emails are trimmed and lowercased. Duplicates in the request or already in that survey are skipped. Blank strings are ignored; null or malformed addresses return **400**. All addresses are validated before inserting. The recipients array contains only newly added recipients. Raw invitation tokens and token hashes are never returned.

## 7. Upload recipients as CSV

**POST `http://localhost:8081/api/v1/surveys/{surveyId}/recipients/upload`**

Request: multipart form data with a file field named **`file`**. CSV content:

```csv
email
student1@usiu.ac.ke
student2@usiu.ac.ke
```

Browser request example:

```javascript
const data = new FormData();
data.append("file", fileInput.files[0]);
const response = await fetch(
  `${surveyBaseUrl}/api/v1/surveys/${surveyId}/recipients/upload`,
  { method: "POST", body: data }
);
const result = await response.json();
```

Do not set Content-Type manually: the browser supplies the multipart boundary.

Response — **200 OK**: the same import-summary shape as section 6. For two new recipients, `added` is 2, `duplicates` and `ignoredBlank` are 0, and `recipients` contains their two DTOs.

The header must be exactly `email`, with one column. Maximum 10,000 rows, 1 MB per file, and 2 MB per multipart request. Malformed files/addresses return **400**; oversized uploads return **413**.

## 8. Publish a survey

**POST `http://localhost:8081/api/v1/surveys/{surveyId}/publish`**

No request body. Publishes a DRAFT with at least one valid question.

Response — **200 OK**: the full survey object from section 3, with `status: "ACTIVE"` and refreshed `updatedAt` when no future start date is configured. A future start date produces `status: "SCHEDULED"`.

Important MVP limitation: scheduled surveys do not automatically activate. For an immediately testable flow, use no start date or a start date that has already passed. An expired end date prevents publishing. Publishing again or publishing from another status returns **409**.

## 9. Send invitation emails

**POST `http://localhost:8081/api/v1/surveys/{surveyId}/send`**

No request body. Sends invitations to PENDING recipients of an ACTIVE survey within its configured dates.

Sample response — **200 OK**:

```json
{
  "sent": 8,
  "failed": 1,
  "skipped": 0
}
```

Show the counts to the staff user: HTTP 200 does not mean every email succeeded. Failures do not stop the remaining sends. SENT and FAILED recipients are not automatically retried by this endpoint. `skipped` can include recipients claimed by another concurrent send operation.

The email contains a respondent link such as `http://localhost:8082/survey/{token}`. Tokens are delivered in email, not in the send response. Locally, open Mailpit at `http://localhost:8025` to read captured invitations; Mailpit does not deliver them to real inboxes. Invalid mail/from/frontend URL configuration can return **503**; invalid survey state returns **409**.

## 10. Close or delete a survey

**POST `http://localhost:8081/api/v1/surveys/{surveyId}/close`**

No request body. Closes an ACTIVE or SCHEDULED survey. Response — **200 OK**: the complete survey object with `status: "CLOSED"` and refreshed `updatedAt`. Further respondent access is rejected. An invalid transition, including closing an already closed survey, returns **409**.

**DELETE `http://localhost:8081/api/v1/surveys/{surveyId}`**

No request body. Permanently deletes the survey document. Response — **204 No Content**, with no JSON body. Do not call `response.json()` on a 204 response. Missing survey returns **404**. This operation does not cascade-delete recipients or submitted responses; use a confirmation dialog before deletion.

## 11. Load the respondent survey

**GET `http://localhost:8082/api/v1/public/surveys/{token}`**

No request body. Validates the invitation and returns the definition needed to render a form. Use the token from the invitation link, not a survey ID or recipient ID.

Sample response — **200 OK**:

```json
{
  "surveyId": "6af19223fe5ed42e1bcec898",
  "title": "ICT Services Feedback",
  "description": "Tell us about your experience with ICT support.",
  "questions": [
    {
      "id": "f3427c35-d754-4e32-a751-c4c54885d8c1",
      "text": "How would you rate ICT support?",
      "type": "RATING",
      "required": true,
      "order": 1,
      "options": [],
      "minRating": 1,
      "maxRating": 5
    },
    {
      "id": "fdcccb30-fc9d-4f1d-972e-781f6480f6af",
      "text": "What should we improve?",
      "type": "TEXTAREA",
      "required": false,
      "order": 2,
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

The public response excludes recipient identity, email, creator details, and token hashes. Sort questions by `order` and use their returned IDs unchanged.

| Question type | Suggested control | JSON answer value |
| --- | --- | --- |
| TEXT | Single-line input | `"ICT Support"` |
| TEXTAREA | Multiline input | `"Improve response time"` |
| SINGLE_CHOICE | Radio buttons or select | `"Online"` matching an option exactly |
| MULTIPLE_CHOICE | Checkboxes | `["Wi-Fi", "Email"]` matching configured options |
| RATING | Number/rating control bounded by min/max | `4` as a number |
| YES_NO | Yes/No controls | `true` or `false` as a boolean |

Choice questions need nonempty options when authored. Ratings need integer min/max bounds with min strictly less than max; submitted numeric ratings may be fractional within the inclusive bounds. Preserve `false` and `0` as answers; they are not missing values.

The backend already serves a browser form at **`http://localhost:8082/survey/{token}`**. That URL returns HTML and uses these public APIs automatically; it is not a JSON endpoint.

## 12. Submit answers

**POST `http://localhost:8082/api/v1/public/surveys/{token}/responses`**

Validates answers against the current survey definition, saves them, and arranges recipient completion notification. Do not send email, recipientId, timestamps, or survey settings.

Sample request matching section 11:

```json
{
  "answers": [
    {
      "questionId": "f3427c35-d754-4e32-a751-c4c54885d8c1",
      "value": 4
    },
    {
      "questionId": "fdcccb30-fc9d-4f1d-972e-781f6480f6af",
      "value": "Please improve response time."
    }
  ]
}
```

Sample response — **200 OK**:

```json
{
  "success": true,
  "message": "Thank you for your feedback."
}
```

Display the returned message; it may be customized by the survey author. Optional unanswered questions may be omitted. Required questions must be answered. Unknown question IDs, duplicate question IDs, null values, wrong types, invalid options, and out-of-range ratings return **400**.

Disable the submit button while a request is pending. A single-response invitation cannot submit twice, including concurrent requests. Do not automatically retry a POST after a network error: it may already have saved. Multiple-response surveys have no client idempotency-key support, so retries can create another response. A successful submission remains successful if the completion callback is temporarily unavailable; the backend retries that notification.

Anonymous answer records contain no recipient identity. Avoid asking for identifying information in free-text fields when anonymity matters. Do not log tokens or answers, send them to analytics, or persist them in browser storage. Render titles, descriptions, options, and messages as text rather than injecting HTML. Public API responses use `Cache-Control: no-store`.

## 13. Error handling

Handled errors generally use `application/problem+json`:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "title: must not be blank",
  "instance": "/api/v1/surveys"
}
```

This example is a survey-creation validation error. Public respondent errors use a fixed `/api/v1/public/surveys` instance so the token is not echoed. Validation detail is a string, not a guaranteed field-error array. Some framework/unhandled survey-service failures use a different envelope; fall back to a generic message when `detail` is absent.

| Status | Meaning/action |
| --- | --- |
| 400 | Invalid request or answers. Keep the user's input and display the validation detail. |
| 404 | Unknown survey or invalid invitation. Show a not-found/invalid-link message. |
| 409 | Staff: lifecycle/edit conflict; refresh current state. Respondent: invitation already completed. |
| 410 | Respondent survey unavailable: inactive, not yet open, closed, archived, or outside its dates. |
| 413 | CSV upload too large. Ask for a smaller file. |
| 502 | Response-service received an unusable upstream definition. Show a temporary service error. |
| 503 | Configuration, database, or upstream service unavailable. Show a temporary service error. |
| 500 | Unexpected server error. Show a generic message. |

Example respondent call:

```javascript
const responseBaseUrl = "http://localhost:8082";

async function submitSurvey(token, answers) {
  const response = await fetch(
    `${responseBaseUrl}/api/v1/public/surveys/${encodeURIComponent(token)}/responses`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      cache: "no-store",
      referrerPolicy: "no-referrer",
      body: JSON.stringify({ answers })
    }
  );
  const body = await response.json().catch(() => ({}));
  if (!response.ok) {
    const error = new Error(body.detail || "Unable to submit your response.");
    error.status = response.status;
    throw error;
  }
  return body; // { success: true, message: "..." }
}
```

The UI should catch both HTTP errors and network failures, keep input on recoverable validation errors, and show a terminal state for invalid, completed, or unavailable invitations.

## 14. Integration checklist

- Configure staff and respondent API URLs separately; keep server-only mail/database/fingerprint secrets out of frontend code.
- Use the management APIs only for staff screens and public APIs for respondent screens.
- Preserve backend-generated IDs; treat PUT as a full replacement.
- Test all six answer types, optional fields, invalid input, and duplicate submissions.
- Test the flow: create → recipients → publish → send → open email link → GET public definition → POST answers.
- Do not call internal completion endpoints: submission handles completion automatically.
- Use Swagger for interactive API exploration and the Postman collection for the existing end-to-end workflow.

Further contracts: [Survey API](SURVEY_API.md), [Recipient API](RECIPIENT_API.md), [Response API](RESPONSE_API.md), and [Respondent form](RESPONDENT_FORM.md).

## 15. Survey dashboard APIs

See [Reporting guide](REPORTING.md) for full response examples, chart calculations, privacy suppression, and a live polling example.

| Method | URL on response-service (8082) | Use |
| --- | --- | --- |
| GET | `/api/v1/reports/surveys/{surveyId}/summary` | Cards and participation |
| GET | `/api/v1/reports/surveys/{surveyId}/questions` | Charts and question statistics |
| GET | `/api/v1/reports/surveys/{surveyId}/questions/{questionId}/answers?page=0&size=20` | Written feedback |

Refresh every `refreshIntervalSeconds` (default 15), update charts without reloading the page, and pause polling in hidden tabs. Report APIs are unprotected while authentication remains deferred. Published question types/options/rating bounds cannot be changed.
