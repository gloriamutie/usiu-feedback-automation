# Per-survey dashboard reporting

**Dashboard choice: Power BI.** See the [Power BI starter and setup guide](powerbi/README.md). It uses imported API snapshots; the 15-second browser polling example applies only to a custom web dashboard.

Reporting is implemented in response-service on port **8082**. Authentication is deferred as agreed. These staff APIs are currently unprotected and must be restricted before production deployment.

## Live dashboard updates

Use **polling**, not page reloads. Load summary and question results when the dashboard opens, then fetch fresh snapshots every **15 seconds** by default. A committed response appears on the next successful refresh. This is near-real-time rather than an instant server push. No WebSocket, SSE connection, event broker, or additional microservice is required.

The report responses include `generatedAt` and `refreshIntervalSeconds`. Display a “Last updated” timestamp and update existing cards/charts. Keep old data visible if a refresh fails, label it stale, and retry with backoff. Pause requests in hidden tabs and stop polling when leaving the dashboard. Poll written feedback only while that panel is open, or refresh it manually.

Survey details and invitation counts come from survey-service through an internal HTTP request. Answer totals and distributions come directly from MongoDB aggregations in response-service. There is no reporting cache to invalidate. Reads across collections/services are not an atomic snapshot: a new submission may briefly precede its completion callback, and independently fetched reports can differ during concurrent writes. Do not interpret this as missing submissions.

## Endpoints for the frontend

All three GET endpoints return JSON and `Cache-Control: no-store`. Replace `{surveyId}` with the ID from survey creation/listing; no invitation token is needed.

| Method and URL | Purpose |
| --- | --- |
| `GET http://localhost:8082/api/v1/reports/surveys/{surveyId}/summary` | Survey metadata and participation cards |
| `GET http://localhost:8082/api/v1/reports/surveys/{surveyId}/questions` | Question charts, answer/skipped counts, rating statistics |
| `GET http://localhost:8082/api/v1/reports/surveys/{surveyId}/questions/{questionId}/answers?page=0&size=20` | Written TEXT/TEXTAREA feedback |

No request body is needed. Reports work for DRAFT, ACTIVE, CLOSED, and other existing survey statuses, including surveys with no submissions. A deleted/missing survey returns 404, even if orphaned responses remain.

### Summary sample

```json
{
  "surveyId": "6af19223fe5ed42e1bcec898",
  "title": "ICT Services Feedback",
  "description": "Share your experience",
  "department": "ICT",
  "status": "ACTIVE",
  "startDate": null,
  "endDate": null,
  "anonymous": true,
  "allowMultipleResponses": false,
  "totalRecipients": 10,
  "sent": 8,
  "failed": 1,
  "pendingDelivery": 1,
  "completedInvitations": 6,
  "pendingInvitations": 4,
  "totalSubmissions": 6,
  "participationPercentage": 60.0,
  "resultsSuppressed": false,
  "minimumResponses": 5,
  "generatedAt": "2026-11-23T12:00:00Z",
  "refreshIntervalSeconds": 15
}
```

Participation percentage = completed invitations / total recipients × 100, rounded to two decimal places. It is 0 when there are no recipients. Pending invitations = total recipients minus completed invitations. Delivery counts are separate: a pending response is not the same as a pending email.

Total submissions can exceed completed invitations when multiple responses are allowed, and completed invitations can lag while notifications retry. Do not divide submission count by recipients and label it participation.

### Question-results sample

```json
{
  "surveyId": "6af19223fe5ed42e1bcec898",
  "resultsSuppressed": false,
  "minimumResponses": 5,
  "questions": [
    {
      "questionId": "f3427c35-d754-4e32-a751-c4c54885d8c1",
      "text": "Rate ICT support",
      "type": "RATING",
      "order": 1,
      "resultsSuppressed": false,
      "answeredCount": 5,
      "skippedCount": 1,
      "distribution": [
        { "value": 4.0, "count": 2, "percentage": 40.0 },
        { "value": 5.0, "count": 3, "percentage": 60.0 }
      ],
      "average": 4.6,
      "minimum": 4.0,
      "maximum": 5.0,
      "unrecognizedAnswerCount": 0
    }
  ],
  "generatedAt": "2026-11-23T12:00:00Z",
  "refreshIntervalSeconds": 15
}
```

Questions are returned in `order`. Percentages use that question's nonempty answered-submission count, not total recipients or all submissions. Blank text, null, and empty multiple-choice lists count as skipped. Optional questions can therefore have different denominators.

| Type | Interpretation |
| --- | --- |
| SINGLE_CHOICE | One bucket per configured option, including zero counts |
| MULTIPLE_CHOICE | Count selections per option; each answered submission contributes at most once per option; percentages may sum above 100% |
| RATING | Buckets for observed numeric values, plus weighted mean and observed minimum/maximum; fractional ratings remain supported |
| YES_NO | Boolean true/false buckets, including zero counts |
| TEXT / TEXTAREA | Answered/skipped counts, empty distribution, null numeric statistics; fetch content through the written-feedback endpoint |

Sort numeric rating buckets numerically when drawing the chart. `unrecognizedAnswerCount` flags historical values incompatible with the current definition; for multiple choice it counts unmatched selections, otherwise unmatched answers. Never silently display these as valid configured options. Published question types, option lists, and rating bounds are now immutable to prevent future schema drift. Wording/order may still change; reporting uses the current wording, not a versioned snapshot.

### Written feedback sample

```json
{
  "surveyId": "6af19223fe5ed42e1bcec898",
  "questionId": "fdcccb30-fc9d-4f1d-972e-781f6480f6af",
  "page": 0,
  "size": 20,
  "totalElements": 5,
  "totalPages": 1,
  "resultsSuppressed": false,
  "answers": ["Improve Wi-Fi coverage", "More support hours", "Faster replies", "Better instructions", "Helpful team"]
}
```

`page` is zero-based; `size` must be 1–100. Pages beyond the end return an empty answers array. Results use a stable internal document order; no document IDs or submission timestamps are returned. Concurrent inserts can change page counts. The endpoint rejects non-text question types with 400.

## Anonymous privacy

Anonymous question results are suppressed until at least five submissions exist, by default. Each optional question must also have at least five nonempty answers before its results or written content are returned. Below the survey threshold, the question-results list is empty. Below a question threshold, that question has `resultsSuppressed: true`, empty distribution, null statistics, and zero placeholder counts; **show “Insufficient responses”, not zero actual answers**. Suppressed written pages have an empty list and zero placeholder totals.

Participation cards remain visible. This minimum is a disclosure precaution, not a guarantee of anonymity: small result buckets, repeated live observations, identifiable free text, and privileged access can still reveal information. The threshold uses submission counts, not distinct participants; multiple-response surveys require particular care. Reports never join answer documents to recipients and expose no email, recipientId, responseId, token fingerprint, or individual submission timestamp.

Do not feed written feedback or invitation data into browser analytics. Render all text safely as text. Do not label non-anonymous surveys anonymous. Access control remains deferred.

## Configuration

Set these environment variables on **response-service**, then restart it:

| Variable | Default | Constraint |
| --- | --- | --- |
| `REPORT_REFRESH_INTERVAL_SECONDS` | `15` | At least 5; suggested polling interval returned to the frontend |
| `REPORT_ANONYMOUS_MINIMUM_RESPONSES` | `5` | At least 1; lower values reduce disclosure protection |

`SURVEY_SERVICE_BASE_URL` continues to select survey-service. The existing client timeouts apply: connection 3 seconds, read 5 seconds. No new database or credentials are needed.

## Polling example

This example fetches only report GET endpoints. It avoids overlapping refreshes, stops when disposed, pauses in hidden tabs, times out stalled requests, and backs off after failures. Pass UI functions that update existing charts/cards or show a stale-data notice.

```javascript
function startSurveyDashboard({ baseUrl, surveyId, render, showStale }) {
  let stopped = false, loading = false, timer, controller;
  let delay = 15000;
  const path = `${baseUrl}/api/v1/reports/surveys/${encodeURIComponent(surveyId)}`;

  async function refresh() {
    if (stopped || loading) return;
    if (document.hidden) {
      timer = setTimeout(refresh, delay);
      return;
    }
    loading = true;
    controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 12000);
    try {
      const fetchJson = async suffix => {
        const response = await fetch(`${path}/${suffix}`, {
          cache: "no-store", signal: controller.signal
        });
        if (!response.ok) throw new Error(`Report request failed (${response.status})`);
        return response.json();
      };
      const [summary, questions] = await Promise.all([
        fetchJson("summary"), fetchJson("questions")
      ]);
      if (!stopped) {
        render({ summary, questions });
        delay = Math.max(5, summary.refreshIntervalSeconds) * 1000;
      }
    } catch (error) {
      controller.abort();
      if (!stopped) showStale(error); // Keep previous chart data visible.
      delay = Math.min(60000, delay * 2);
    } finally {
      clearTimeout(timeout);
      loading = false;
      if (!stopped) timer = setTimeout(refresh, delay);
    }
  }
  function onVisibilityChange() {
    if (!document.hidden) { clearTimeout(timer); refresh(); }
  }
  document.addEventListener("visibilitychange", onVisibilityChange);
  refresh();
  return () => {
    stopped = true;
    clearTimeout(timer);
    controller?.abort();
    document.removeEventListener("visibilitychange", onVisibilityChange);
  };
}
```

Call the returned cleanup function when navigating away. Apply the same proxy/CORS setup described in [Frontend guide](FRONTEND_GUIDE.md) if the dashboard uses another origin. Polling is a frontend behavior: changing the environment variable does not push data by itself.

## Error responses and testing

- 400: invalid pagination or non-text written-feedback question.
- 404: unknown survey/question.
- 502: malformed reporting metadata from survey-service.
- 503: survey-service or response storage unavailable.
- Unexpected errors: generic 500.

Errors follow the existing ProblemDetail handling. The current response-service error `instance` remains `/api/v1/public/surveys` for compatibility; use HTTP status/detail rather than this field to identify the failed dashboard route.

Test manually:

```bash
curl http://localhost:8082/api/v1/reports/surveys/SURVEY_ID/summary
curl http://localhost:8082/api/v1/reports/surveys/SURVEY_ID/questions
curl 'http://localhost:8082/api/v1/reports/surveys/SURVEY_ID/questions/QUESTION_ID/answers?page=0&size=20'
```

Submit an answer through a real invitation, then repeat the GET calls: submission counts update after commit and invitation counts after completion notification. For anonymous chart tests, reach the configured minimum; do not confuse suppression with a storage failure.

Unit/controller tests cover calculations, suppression, validation, and route behavior. `ReportIntegrationTest` uses real MongoDB in a randomly named disposable database and checks aggregation, blank-answer filtering, survey isolation, text pagination, HTTP output privacy, and fresh results after insertion. Enable live tests with `TEST_MONGODB_URI=mongodb://localhost:27017` and run `mvn test` in each service. Existing response-flow tests require replica-set MongoDB.

## Scope and limits

This change supplies backend dashboard APIs and integration guidance; it does not create a staff frontend, export endpoint, authentication, cross-survey comparisons, or an event-stream infrastructure. No completion queue or submission persistence behavior is changed. Existing stored answers are not migrated. Reporting thresholds do not protect direct database access. Queries aggregate persisted answers on each refresh; large datasets/high dashboard concurrency may later justify precomputed aggregates, indexes tuned to measured workloads, or push notifications.
