# Respondent form

A single plain HTML/CSS/JavaScript page is served by ms-response-service. There is no React application, package installation, separate frontend server, or frontend deployment.

## Open a survey

1. Restart response-service to load RespondentFormController and the new static assets.
2. Set survey-service's environment variable `SURVEY_FRONTEND_BASE_URL=http://localhost:8082` and restart survey-service. This is also the new application.properties default; an existing IntelliJ/environment override of localhost:3000 must be changed.
3. Create/publish a survey and send its invitation using the existing APIs/Postman workflow.
4. In Mailpit, open the captured email and click **Complete Survey**. It opens `http://localhost:8082/survey/{rawToken}`.
5. Fill in the displayed questions and select **Submit feedback**. The page displays the backend's thank-you message after successful storage.

Existing emails still contain their original link. If an old email points to localhost:3000, keep the exact token and open it at localhost:8082 instead; no new recipient or token is required while that token remains valid. SENT recipients are not resent automatically by the send endpoint.

Only response-service needs to serve the page. Survey-service remains responsible for validating the invitation, and MongoDB must support the existing submission transactions. The SUBMISSION_FINGERPRINT_SECRET requirement is unchanged. Authentication and a staff survey-management frontend are not introduced.

## Behavior

- Loads the current definition from same-origin `GET /api/v1/public/surveys/{token}`.
- Uses returned backend question IDs unchanged, sorts display by order, and renders TEXT, TEXTAREA, SINGLE_CHOICE, MULTIPLE_CHOICE, RATING, and YES_NO.
- Checks required values, configured choices, numeric bounds, and answer types. Server validation remains authoritative.
- Sends number/boolean/string-array JSON values rather than converting every answer to text. A required No/false or rating zero remains valid when inside the rating bounds.
- Omits unanswered optional questions rather than submitting null values.
- Disables the submit button during a request and blocks queued duplicate click handlers. The existing unique fingerprint ledger still enforces server-side single-response protection.
- Displays invalid-link (404), unavailable/closed/out-of-window (410), already-submitted (409), loading, saved, and service/network-error states.
- Keeps entered answers on the current page after a correctable validation/server error. It does not automatically retry POST requests. Ambiguous network/server results explicitly warn that answers may already have been saved, especially for multiple-response surveys.
- Missing-token links display instructions to open the invitation email.

## Privacy and browser security

Token and answers are not written to localStorage, sessionStorage, cookies, analytics, or console logs. All survey/option/error/thank-you text is inserted with textContent or text nodes, never interpreted as HTML. The page has no external fonts, scripts, trackers, or images. It is non-cacheable, sets a no-referrer policy and a same-origin Content Security Policy, and cannot be framed through that policy.

The raw token remains in the invitation URL by the existing API design; the browser history and deployment access logging still need appropriate handling. Anonymous storage retains the existing protections and correlation limitations documented in PRIVACY.md. The form reminds respondents to avoid identifying details; free-text content cannot be guaranteed anonymous automatically.

## Files and deployment

- controller/RespondentFormController.java serves `/survey/{token}` and missing-token variants with security headers; it is hidden from the JSON REST OpenAPI specification.
- static/respondent/index.html is the page shell.
- static/respondent/survey.css provides the responsive layout, visible focus treatment, and reduced-motion support.
- static/respondent/survey.js handles rendering, API calls, progress, validation feedback, and result states.
- static/respondent/survey-core.mjs contains testable question preparation and typed answer conversion.

The page and APIs share port 8082, so no CORS change is needed. A reverse proxy should route `/survey`, `/respondent`, and `/api/v1/public` to the same response-service at the origin root. Subpath/context-path hosting would need matching asset/API URL adjustments. Set SURVEY_FRONTEND_BASE_URL to that public origin when deploying; do not leave production emails pointing to localhost.

## Verification

`mvn test` includes page route, security header, MIME/static asset, and Swagger exclusion checks. Pure JavaScript validation tests can also be run with Node 18+ (Node is only a test tool, not a runtime dependency):

```bash
cd ms-response-service
node src/test/javascript/survey-core.test.mjs
```

Browser QA used headless Chrome against a temporary local server with synthetic survey definitions. It exercised all question controls, typed zero/false submissions, double-submit prevention, success, invalid, closed, completed, and unavailable states. No real invitation, external email, or application database response was used for browser QA.
