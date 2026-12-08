# Survey invitation emails

## Configuration

Spring Mail reads its connection settings from environment variables. No credentials or sender address are committed to the repository.

| Variable | Purpose | Default |
| --- | --- | --- |
| MAIL_HOST | SMTP hostname | localhost |
| MAIL_PORT | SMTP port | 1025 |
| MAIL_USERNAME | SMTP username | empty |
| MAIL_PASSWORD | SMTP password | empty |
| MAIL_FROM | Sender mailbox, optionally with display name | empty; required to send |
| SURVEY_FRONTEND_BASE_URL | Frontend base URL, without `/survey/{token}` | http://localhost:8082 |
| MAIL_SMTP_AUTH | Enable SMTP authentication | false |
| MAIL_SMTP_STARTTLS_ENABLE | Enable SMTP STARTTLS | false |

For an authenticated provider, set MAIL_SMTP_AUTH=true and enable STARTTLS as required by the provider. Connection, read, and write timeouts are five seconds. Supply secrets through the process environment or a secret manager; do not commit them. The frontend URL must be an HTTP(S) base URL without credentials, query parameters, or a fragment.

Local development can enable the optional Mailpit capture server on localhost:1025 with `docker compose --profile mail up -d --wait`; its HTTP API/UI is at localhost:8025. No external relay is configured. Set MAIL_FROM to a valid sender address. The default frontend produces `http://localhost:8082/survey/{token}`. With SURVEY_FRONTEND_BASE_URL=https://feedback.usiu.ac.ke, emails link to `https://feedback.usiu.ac.ke/survey/{token}`.

An empty/invalid MAIL_FROM or invalid frontend URL returns 503 on send before claiming any recipients. Missing mail configuration does not prevent application startup, survey CRUD, or imports.

## Send invitations

Publish the survey first, import recipients, configure SMTP, then call:

```bash
curl -X POST http://localhost:8081/api/v1/surveys/SURVEY_ID/send
```

Only ACTIVE surveys may be sent. If dates are configured, startDate must be at or before now and endDate must be strictly after now. DRAFT, SCHEDULED, CLOSED, ARCHIVED, future-start, and expired surveys return 409. A missing survey returns 404. Automatic scheduled activation remains deferred.

The request runs synchronously and selects only recipients whose deliveryStatus is PENDING. SENT and FAILED recipients are not resent automatically. A batch with no pending recipients returns zero counts. Example 200 response:

```json
{"sent": 2, "failed": 1, "skipped": 0}
```

Each message goes to exactly one recipient. The UTF-8 HTML template lives at `ms-survey-service/src/main/resources/templates/survey-invitation.html`. It contains the requested greeting, survey title/description, Complete Survey button/link, and USIU-Africa sign-off. Survey text is HTML-escaped and subject line breaks are removed.

Successful SMTP acceptance sets deliveryStatus=SENT and sentAt to the backend clock. SMTP or message-preparation failure sets deliveryStatus=FAILED and sentAt=null, then processing continues with the remaining recipients. SENT means the SMTP call succeeded; it does not confirm mailbox delivery. The response contains counts only, with no raw tokens, token hashes, or SMTP exception details.

## Token approach

Imported recipients already contain a SHA-256 hash, but their raw import token was intentionally discarded. Sending therefore generates a fresh 256-bit SecureRandom token for each initial invitation:

1. Atomically claim the pending recipient and replace tokenHash with SHA-256 of the fresh raw token.
2. Wait for MongoDB to acknowledge the claim/hash update before contacting SMTP.
3. Build `/survey/{rawToken}` and send it in the email while the raw token is in memory.
4. Persist SENT/sentAt or FAILED/null and clear the internal claim flag.

The raw token is never stored in MongoDB, returned in an API response, or deliberately logged. It exists transiently for message construction and transmission to the SMTP server. A unique tokenHash collision is retried up to three times before SMTP is contacted. Existing SENT recipients retain their hash/link on subsequent send requests.

## Concurrent and interrupted sends

An internal `invitationInProgress` field is stored on recipient documents and excluded from response DTOs. The MongoDB claim requires both PENDING and an unclaimed recipient; it updates the hash and claim flag in one document operation. Concurrent requests that lose this claim skip the recipient without sending or changing the winner's hash. `skipped` counts recipients another worker already claimed or completed between selection and claim.

Database persistence failures differ from SMTP failures. Failure to save the claim prevents sending. Failure to record the delivery result aborts the batch and leaves the claim in place, so a subsequent request cannot silently rotate a potentially delivered link. Process termination can also leave an in-progress PENDING recipient.

There is no automatic claim timeout or FAILED retry endpoint in this increment. An operator must reconcile interrupted attempts with SMTP delivery records before changing their delivery status or clearing a claim, and must ensure no worker is still sending that recipient. SMTP and MongoDB do not share a transaction, so exactly-once email delivery cannot be guaranteed. This conservative claim design avoids automatic duplicate sends and link invalidation after an uncertain delivery.

## Tests

Run `mvn test` in ms-survey-service. Tests mock JavaMailSender and repositories; they create local MIME messages for content assertions without SMTP connections. Coverage includes HTML escaping, sender/subject/recipient, configurable URLs, matching persisted token hashes, save-before-send ordering, sent/failed timestamps, continuation after mail failures, eligibility, configuration validation, claim conflicts, hash collision retry, persistence failures, and controller responses. Atomic update filters are checked with a mocked MongoTemplate; live SMTP and MongoDB are not exercised.
