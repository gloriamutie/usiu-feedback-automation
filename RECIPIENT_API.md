# Survey recipients and audiences

Recipients are separate documents in `feedback_surveys.survey_recipients`. Surveys contain no recipient array. Each recipient references its survey by `surveyId`; imports require the survey to exist.

## Audience configuration

Survey creation/update accepts these optional fields alongside the existing survey fields:

```json
{
  "title": "Course feedback",
  "audienceSelection": "TARGETED",
  "targetSource": "CSV"
}
```

`audienceSelection` supports ALL and TARGETED, defaulting to TARGETED. `targetSource` supports MANUAL and CSV in this MVP, defaulting to MANUAL. SCHOOL, DEPARTMENT, and PROGRAM are reserved enum values; attempting to configure them returns 400.

These are survey-level audience configuration fields. ALL denotes an intended university-wide audience, while TARGETED denotes a selected subset. Both currently require explicitly importing the email addresses; there is no university directory expansion or filtering yet. The manual endpoint always processes supplied JSON addresses; the upload endpoint always processes a CSV. Imports do not rewrite the survey's audience configuration, so manual and CSV imports may be combined.

## Manual import

```bash
curl -X POST http://localhost:8081/api/v1/surveys/SURVEY_ID/recipients \
  -H 'Content-Type: application/json' \
  -d '{"emails":["student1@usiu.ac.ke","student2@usiu.ac.ke"]}'
```

## CSV import

Use multipart field `file`:

```bash
curl -X POST http://localhost:8081/api/v1/surveys/SURVEY_ID/recipients/upload \
  -F 'file=@recipients.csv;type=text/csv'
```

Example UTF-8 CSV:

```csv
email
student1@usiu.ac.ke
student2@usiu.ac.ke
```

The file must have exactly one column with header `email`. Quoted fields, CRLF/LF line endings, a UTF-8 BOM, and blank rows are supported. Malformed CSV, unexpected columns, invalid UTF-8, empty files, and malformed addresses return 400. CSV parsing uses Apache Commons CSV rather than splitting lines or commas manually. A header-only file is a valid no-op.

Imports allow up to 10,000 entries/rows (including blank rows). Multipart uploads are limited to 1 MB per file and 2 MB per request; oversized uploads return 413.

## Validation and deduplication

Addresses are stripped of surrounding whitespace and lowercased with Locale.ROOT. The application deliberately treats the entire email address as case-insensitive. Jakarta email validation and a 254-character maximum apply; blank entries/rows are skipped, while null JSON entries are rejected. Email validation checks syntax, not mailbox existence or domain ownership.

All addresses are validated before any insert. A malformed address rejects the entire input without inserting its valid rows. Repeated addresses within an import and existing recipients for the same survey are skipped. Reimporting never rotates an existing recipient's token or resets its statuses. The same email may be used in different surveys with different tokens.

Both endpoints return 200 with an import summary and DTOs for newly created recipients only:

```json
{
  "added": 1,
  "duplicates": 1,
  "ignoredBlank": 0,
  "recipients": [
    {
      "id": "recipient-id",
      "surveyId": "survey-id",
      "email": "student1@usiu.ac.ke",
      "deliveryStatus": "PENDING",
      "responseStatus": "PENDING",
      "sentAt": null,
      "respondedAt": null,
      "createdAt": "2026-11-08T12:00:00Z"
    }
  ]
}
```

Unknown surveys return 404. Invalid input returns 400 ProblemDetail JSON. Inserts are individually atomic; infrastructure failures can leave an import partially applied. Retrying is safe because existing survey/email pairs are skipped.

## Tokens and persistence

Every new recipient gets 32 bytes from Java SecureRandom, encoded as a URL-safe Base64 token without padding (256 bits of randomness). Only the SHA-256 hash of the encoded token is stored, as a 64-character lowercase hex string in `tokenHash`.

The raw token exists transiently inside `RecipientTokenService.TokenMaterial`. It is not stored in MongoDB, logged, or returned by these APIs. Imports discard the transient raw token. The [invitation send endpoint](INVITATION_EMAILS.md) generates a fresh token, persists its replacement hash before SMTP, and uses that raw token immediately in the email URL; hashes cannot recover previously generated raw tokens. Response-service reports completed submissions through the [completion callback](RESPONSE_API.md).

Recipient domain fields (retained in survey-service only) are id, surveyId, email, tokenHash, deliveryStatus, responseStatus, sentAt, respondedAt, and createdAt. An internal invitationInProgress flag supports atomic email-send claims and is excluded from DTOs. New delivery/response statuses are PENDING, sentAt/respondedAt are null, and createdAt comes from the backend UTC clock. DeliveryStatus also defines SENT/FAILED; ResponseStatus also defines COMPLETED.

Indexes installed automatically at service startup:

| Index | Keys | Unique |
| --- | --- | --- |
| recipient_survey_id | surveyId ascending | No |
| survey_email_unique | surveyId ascending + email ascending | Yes |
| recipient_token_hash_unique | tokenHash ascending | Yes |

MongoDB must be running at application startup so these constraints can be created. Concurrent duplicate survey/email inserts are counted as duplicates. An unexpected hash collision retries with a fresh token up to three times, then returns 409. Tests verify index definitions and MongoDB mapping without a live database; the application context smoke test explicitly disables automatic index creation.
