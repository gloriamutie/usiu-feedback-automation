# Anonymous response privacy

The previous response model always stored recipientId and a plaintext `surveyId:recipientId` duplicate key alongside answers. Its completion retry flag also kept that identity attached after sending the callback. Anonymous surveys therefore had a direct, permanent recipient-to-answer link even though recipient email was never copied.

## New persistence boundaries

For a survey validated with settings.anonymous=true, the final `survey_responses` document contains only the answer record: id, surveyId, answers, and submittedAt. Spring Data may also write its static type discriminator. There is no recipientId, email, raw token, tokenHash, token fingerprint, participation fingerprint, duplicate key, or notification ID on the answer document. This holds while completion delivery is pending as well as after it succeeds.

Non-anonymous submissions may retain recipientId. Anonymity is decided from the validated survey definition at submission time; changing survey settings later does not retroactively anonymize previously identified records. Already anonymous responses cannot be joined back through a stored response-to-invitation reference.

Three separate collections handle control state:

| Collection | Stored data | Purpose |
| --- | --- | --- |
| submission_fingerprints | HMAC-SHA-256 ID and surveyId | Permanent participation marker, with no response/recipient ID, token, answers, or timestamp |
| completion_notifications | Random UUID and SHA-256 token fingerprint | Temporary notification queue, with no survey/response/recipient ID or answers; deleted after acknowledgement |
| privacy_metadata | Fixed key-binding ID and HMAC key check | Detect accidental fingerprint-key changes without storing the key |

The ledger's keyed fingerprint is derived from a length-delimited surveyId/recipientId tuple **in memory**. A keyed digest prevents a database-only reader from simply hashing candidate recipient IDs to match participation. It is stable across access-token reissues. Single-response submissions insert this fingerprint under MongoDB's unique `_id` constraint; duplicates cannot insert. Multiple-response submissions upsert the same participation marker, so subsequently disabling multiple responses does not lose knowledge of prior participation.

The final answer record has no copy of this fingerprint and no foreign key to either control collection. All three writes—participation marker, answers, and temporary notification—commit in one MongoDB transaction. A failed answer or notification insert rolls back the marker too. MongoDB-labeled transient transaction errors are retried; uncertain commit results are not blindly replayed. This preserves duplicate protection without leaving identity on the answers.

## Completion without copying recipient identity

Normal response submissions notify this survey-service endpoint:

```http
POST /internal/v1/survey-access-fingerprints/{fingerprint}/completed
```

The fingerprint is SHA-256 of the raw access token. Survey-service resolves it using its existing unique tokenHash index, then performs the existing idempotent recipient completion update. Recipient identity remains in survey-service. The original `/internal/v1/recipients/{recipientId}/completed` endpoint remains available for compatibility and legacy migration.

Response-service never persists the raw token. The hash-only queue survives network failure and is deleted after the callback succeeds. Repeated callbacks preserve the first respondedAt timestamp. A token fingerprint is not a usable bearer token for the public survey APIs, which hash the raw input again. The completion endpoint remains an internal service contract under the existing deferred-authentication scope.

## Privacy trade-off

This design removes the direct permanent link between an anonymous answer document and the invitation. It does **not** promise anonymity against every observer:

- Survey-service still knows who was invited and who completed a survey.
- A reader with both the response-service fingerprint secret and candidate recipient IDs can determine participation, but the ledger has no pointer to an answer document.
- A reader with access to both databases can correlate a pending token-fingerprint notification with its recipient until the notification is deleted.
- submittedAt, respondedAt, small audiences, recognizable free-text answers, live request observation, backups, oplogs, and transaction/change-stream metadata can enable correlation. Separation of collections cannot conceal co-occurring database writes from a privileged database administrator.

Avoid putting names/emails into anonymous questions or asking for identifying free text. Keep secrets, request bodies, token URLs, and fingerprints out of application/proxy tracing and restrict administrative access to control collections and database history. Stronger anonymity against timing/traffic analysis would need additional measures such as batching and timestamp minimization; those are outside the requested model.

## Required configuration

Set SUBMISSION_FINGERPRINT_SECRET to a securely generated, stable secret of at least 32 random bytes, supplied through the environment/secret manager. For example, generate it **once** with:

```bash
openssl rand -base64 32
```

Persist that generated value in your secret manager and inject the same value into every response-service instance and restart. Do not generate a new value in each startup command. The service has no public/default key: submission fails with 503 when the configured secret is missing or too short. Database key binding also fails closed with 503 if a different key is used later. Do not reset that binding or delete the participation ledger to work around this check; that would undermine duplicate protection. Back up the key; rotation requires a separately planned ledger migration, and key loss cannot be repaired by reversing HMACs.

Atomic multi-document commits require a MongoDB replica set or supported sharded deployment. The local Compose file now starts/initializes single-node rs0 and waits for a writable primary. Response-service's default URI includes `replicaSet=rs0`. Standalone MongoDB is no longer sufficient for response submissions. Production replica-set configuration should advertise hosts reachable from the services; the local setup advertises localhost:27017 for host-run applications.

## Existing data: explicit migration

No existing application database was changed during implementation. The test migrations ran only against randomly named disposable test databases.

New submissions fail closed while pre-redesign response documents containing completionPending remain. This prevents the new ledger from silently ignoring old accepted responses. The migration is explicit and dry-run-first:

1. Stop **all old response-service instances** and writers; do not mix old and new persistence versions.
2. Back up the database and provision the stable fingerprint secret. Ensure MongoDB supports transactions and survey-service is reachable. For an existing standalone deployment, perform the replica-set conversion with preserved data before applying migration.
3. Build the new response-service JAR with `mvn package` in ms-response-service.
4. With MONGODB_URI, SURVEY_SERVICE_BASE_URL, and SUBMISSION_FINGERPRINT_SECRET configured, run a dry run:

```bash
java -jar target/ms-response-service-0.0.1-SNAPSHOT.jar \
  --spring.main.web-application-type=none \
  --feedback.completion-retry-enabled=false \
  --feedback.migrate-legacy-responses=true
```

The command reports a count only and exits. To apply the reviewed migration, run the same command with:

```text
--feedback.legacy-migration-apply=true
```

For each old response, migration first delivers any pending legacy ID-based completion callback. If that fails, migration stops rather than copying identity into the new queue. It then atomically creates/upserts the participation fingerprint and replaces the old response with an allow-list of id, surveyId, answers, submittedAt. All old identity, email, duplicate-key, and outbox fields are removed. **Legacy records are conservatively anonymized even if their original survey was non-anonymous**, because the old response document did not record the anonymity policy. Answers and submission timestamps are preserved.

Migration is restartable per document. Previously migrated rows no longer have the legacy marker; pending callbacks are idempotent. New writes remain blocked until no legacy rows remain. Malformed legacy invitation identities or permanently missing recipients require reconciliation before migration can finish. Historical backups/oplogs are not rewritten by this migration and need an appropriate retention/access policy.

Do not purge ledger entries while their invitations can still accept submissions. Keeping a non-identifying participation marker is necessary to retain duplicate protection after removing recipient identity from answers.

## Verification

Unit tests check conditional identity mapping, keyed/scoped fingerprints, and fail-closed missing-key behavior. Replica-set integration tests inspect BSON directly during pending callbacks and after acknowledgement; they also exercise concurrent duplicates, token reissue, multiple-to-single policy changes, wrong-key rejection, transaction rollback after an outbox failure, and explicit legacy migration. Survey-service tests verify fingerprint-only completion lookup and idempotent completion behavior.
