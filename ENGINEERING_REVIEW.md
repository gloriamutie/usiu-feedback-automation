# Engineering review — 2026-11-08

## Outcome and scope

Both services compile, pass their full `mvn clean test` suites with live MongoDB tests enabled, package as executable JARs, and start successfully on ports 8081/8082 against Docker Compose MongoDB. The actual HTTP → local SMTP capture → token validation → response storage → completion callback flow passed. This is a verified local MVP, with the operational limitations below; it is not a production-readiness/security certification.

No analytics, authentication/authorization, or frontend application code was added. The interrupted review also incorporated the requested conversion from application.yml to **application.properties** in both services; environment overrides and original defaults were preserved. No YAML application configuration remains. docker-compose.yml remains YAML because it is Docker configuration.

## Changes made during review

1. Converted both application configurations to properties and updated all repository documentation references. Clean builds eliminate stale copied YAML resources.
2. Corrected response-service's HTTP error classification: malformed/unreadable survey-service JSON is 502; connection/read failures are 503. Upstream payloads and token-bearing URLs are not included in error text. Added a contract regression test.
3. Added the nonunique response_survey_id index for existing survey-based response lookups and asserted its installation in a live test.
4. Added safe invitation batch totals and completion-deferred warnings. Framework request/database debug logging is bounded to avoid payload/token/identity exposure by default. No SMTP exception contents or notification fingerprints are logged.
5. Added an optional `mail` Compose profile with a loopback-bound Mailpit capture server for a reproducible invitation/token walkthrough. It has no external relay; this is development infrastructure, not a business feature.
6. Rewrote README with exact prerequisites, start/test commands, end-to-end curl examples, database checks, API/index/environment inventories, limitations, and next steps. Updated related email instructions and generated the full repository tree.

## Review of all requested areas

| Area | Assessment and evidence |
| --- | --- |
| 1. Compilation | Java 21 / Maven builds pass for both independent projects. `clean test` was run before and after changes; executable JAR packaging and startup also passed. No root aggregator POM is present or required. |
| 2. Package structure | Conventional controller/service/repository/model/dto/mapper/exception/config layers in com.usiu.feedback.survey and com.usiu.feedback.response. Controllers delegate domain rules; entities are not returned to API consumers. package-info files are intentional package documentation. |
| 3. Naming | ms-survey-service / ms-response-service directory, Maven artifact, Spring application names align. QuestionType/settings DTO duplication is intentional service autonomy; no shared persistence package. Properties filenames and README paths now agree. |
| 4. Mongo indexes | SurveyRecipient has surveyId lookup, unique surveyId+email, and unique tokenHash indexes. The fingerprint ledger, metadata, and notification IDs use unique _id. Added and live-verified response_survey_id. No inappropriate TTL deletes participation markers. See README for the six application collections. |
| 5. Validation | Jakarta nested request validation plus domain rules cover title/text, date ordering, rating configuration, choice options, unique question IDs, valid/normalized emails, CSV limits/encoding, and all six response types. Required false/zero values are accepted. Unknown/duplicate question IDs and invalid options/types are rejected. Most text/request sizes beyond CSV/email remain unbounded (see residual findings). |
| 6. Exceptions | Response-service maps validation/access/upstream/database/unexpected failures to sanitized ProblemDetail and avoids bearer-token error instance URLs. Survey-service has specific 400/404/409/410/413/503 handlers; unhandled/framework failures can still use generic Boot envelopes. Do not claim uniform survey-service error representation. |
| 7. Tokens | 32 SecureRandom bytes, URL-safe Base64, SHA-256 lookup; only hashes persist in survey-service. Raw import tokens are discarded; sending rotates/stores a fresh hash before SMTP. No raw tokens are returned by staff APIs. Access checks ACTIVE status/date/completion; successful/error token responses are non-cacheable. No rate limiting or individual token-revocation workflow exists. |
| 8. Email failures | One message per recipient; escaped HTML and sanitized subject; bounded SMTP timeouts. Atomic claim protects concurrent sends. SMTP/preparation failures mark FAILED and continue; database result failures preserve an uncertain claim rather than blindly resend. SENT means SMTP acceptance only. Claim recovery remains manual. |
| 9. Duplicates | Unique stable keyed fingerprint is separated from final answers. Ledger, answers, and hash-only outbox commit together in MongoDB transactions. Tests verify concurrency, rollback, rotated tokens, and multiple-to-single policy changes. Missing/changed HMAC keys and unmigrated legacy data fail closed. Multiple-response surveys deliberately allow repeated requests. |
| 10. Anonymous privacy | Live BSON contains only _id, surveyId, answers, submittedAt, and static _class metadata for anonymous responses. No recipient/email/token/fingerprint or outbox pointer appears on answer records, including during callback failure. Temporary queue stores only a token fingerprint. Timing/free text/DB history/privileged observation remain correlation channels; see PRIVACY.md. |
| 11. Service calls | RestClient with 3-second connect and 5-second read timeouts; validated token fetch on each public GET/submission; idempotent fingerprint completion callback after commit. No cross-service DB reads or OpenFeign/Cloud. Defensive validation of upstream definitions is partial; no cross-service transaction/snapshot. |
| 12. Environment | DB URIs, SMTP, sender/base URL, upstream base URL, HMAC key, and retry controls are environment-backed. No committed credentials or default privacy key. Standard Spring overrides work. Local Compose replica-set topology is for host-run apps; deployment DNS/topology must be configured separately. |
| 13. Logging | Safe counts/deferred warnings added; no exception payload logging added. Runtime logs were checked against the synthetic raw token, token hash, recipient email, and privacy secret: none appeared. Overrides enabling TRACE/access-body capture can still violate privacy and must be controlled outside this code. |
| 14. Tests | Final clean tests: survey 130 passed; response 52 passed; zero failures/errors/skips. Includes real replica-set persistence/transactions, real RestClient transport to a stub, MVC, validation, privacy/migration, email mocks, and Swagger/schema checks. Actual two-service/capture smoke flow additionally verified. |
| 15. README | Complete runnable local flow, including obtaining the raw token from Mailpit rather than trying to recover a hash. Covers all APIs, six collections/indexes, environment variables, migration, tests, scope limits, and next steps. No fictitious HTTP endpoint for raw Mongo verification: that step uses mongosh. |

## Build and runtime evidence

Commands used the task-local Maven repository `/tmp/feedback-m2` to avoid changing the user's global Maven cache. The final equivalent commands were:

```bash
TEST_MONGODB_URI=mongodb://127.0.0.1:27017 mvn -Dmaven.repo.local=/tmp/feedback-m2 -B clean test -f ms-survey-service/pom.xml
TEST_MONGODB_URI=mongodb://127.0.0.1:27017 mvn -Dmaven.repo.local=/tmp/feedback-m2 -B clean test -f ms-response-service/pom.xml
```

| Verification | Result |
| --- | --- |
| Survey clean test | 130 passed, 0 failed, 0 errors, 0 skipped |
| Response clean test | 52 passed, 0 failed, 0 errors, 0 skipped |
| Both executable JAR packages | BUILD SUCCESS |
| Compose stack | Isolated project feedback-engineering-review; healthy MongoDB replica set and optional capture server |
| MongoDB version used | 7.0.45 via MONGO_IMAGE=mongo:7.0 override |
| Survey application | Started on 127.0.0.1:8081; health 200 UP |
| Response application | Started on 127.0.0.1:8082; health 200 UP |
| Create/import/publish | 201 DRAFT; one recipient added, duplicate/blank skipped; ACTIVE after publish |
| Send | One locally captured invitation; sent=1, failed=0, skipped=0; no external email |
| Public token access | 200, no recipient identity in the public DTO |
| Invalid rating | 400; invalid input not stored |
| Valid response | 200 success/thank-you message |
| Repeated single response | 409; exactly one answer document persisted |
| Recipient | SENT and COMPLETED; sentAt/respondedAt present |
| Anonymous BSON field names | _id, surveyId, answers, submittedAt, _class |
| Notification queue / ledger | Queue empty after acknowledgement; one separate participation marker |
| Index verification | Recipient unique indexes and response_survey_id present; _id is implicitly unique |
| Swagger/OpenAPI | Both real service URLs served successfully; unit/embedded tests cover schemas/examples/statuses |
| Sensitive runtime log scan | No synthetic raw token, token hash, recipient email, or fingerprint secret in application logs |

An initial artifact download was reset by Maven Central; retrying after dependency caching packaged successfully. This was an external transfer failure, not a compilation defect.

The default MongoDB 8.0 image has a [documented host-kernel incompatibility](https://www.mongodb.com/docs/manual/administration/production-notes/#platform-support-notes) on the review host's Linux 7.0.0 kernel. The existing image override was used rather than disabling the server's guard. Results do not assert MongoDB 8 startup support on this host. Local replica-set transactions are exercised according to [Spring Data MongoDB transaction requirements](https://docs.spring.io/spring-data/mongodb/reference/mongodb/client-session-transactions.html).

Only synthetic data and randomly named integration databases were used. The Compose project/volume was isolated from other user stacks. Review processes and the isolated Compose resources are stopped/removed after verification; this document records verification, not a promise that localhost servers remain running. No existing user application database was migrated.

## Residual findings, ordered by practical impact

| Priority | Finding / effect | Recommended treatment |
| --- | --- | --- |
| High, deliberate MVP scope | No authentication, internal routing enforcement, TLS, or rate limits. Admin/internal routes must not be exposed directly to untrusted clients. | Restricted deployment routing and TLS now; scope access-control design separately. No authentication code added. |
| High, operational | Process/DB failure during SMTP can leave claimed PENDING recipients with uncertain delivery. No safe automatic recovery or FAILED resend endpoint. | Reconcile against SMTP records before clearing a claim; plan audited background delivery/claim recovery. Never bulk-reset and resend blindly. |
| High, privacy operations | Fingerprint key loss/change blocks submissions; anonymous correlation via timestamps/free text/history remains possible. | Stable backed-up secret, restricted control-store/history access, retention rules and rehearsed migration. Do not delete the ledger to clear conflicts. |
| Medium | SCHEDULED has no activation job; future-dated surveys do not become ACTIVE automatically. | Avoid future starts for the MVP; implement/test scheduling separately. |
| Medium | Published IDs are immutable but definitions/settings can be edited; survey-service validation and response commit have a cross-service race. | Plan immutable published snapshots/versioned submissions before production concurrency. |
| Medium | Lists/batches are not paginated; sending is synchronous; JSON text/body limits are mostly absent; legacy schema guard scans responses. | Bounded workloads now; later pagination, limits, load tests, background delivery and schema-readiness metadata. |
| Medium | A permanently failing first 100 UUID-ordered completion notifications can delay other entries; invalidated fingerprints need reconciliation. | Operational queue checks; later backoff/dead-letter/admin retry design that does not link identities to answers. |
| Medium | Survey deletion leaves related recipient/response data; Mongo/API/email delivery cannot share one atomic transaction across services. | Explicit retention/orphan policy; preserve accepted answers and idempotent callbacks during reconciliation. |
| Low/medium | Survey-service generic errors are not fully uniform; upstream-definition structural checks are partial. | Future centralized protocol normalization and stronger upstream contract validation, with matching OpenAPI examples. |
| Low | Build reports annotation-processing / Mockito future-JDK warnings; no CI pipeline or root Maven wrapper/aggregator. | Keep Java 21 pinned; plan build-tool hardening before upgrading JDK/test frameworks; add CI that always enables live tests. |

## Delivered inventories and next steps

[README.md](README.md) contains the final compact repository layout, full API list, six MongoDB collections/indexes, environment variable table, runnable seven-step curl/mongosh flow, limitations, and ordered next steps. [REPOSITORY_TREE.txt](REPOSITORY_TREE.txt) lists every repository source/documentation file, excluding generated targets. Existing detailed API/privacy guides remain linked from README.

Prioritize reproducible CI with a replica set, immutable survey definitions/state scheduling, safe asynchronous delivery/retry operations, retention/migration rehearsals, and load/resource bounds. Analytics, authentication implementation, and frontend development remain unintroduced.
