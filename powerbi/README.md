# Power BI survey dashboard starter

Power BI is the chosen staff dashboard tool. This starter imports the existing reporting APIs; no Spring Boot change or direct MongoDB connection is required. These are Power Query M source files, not a finished `.pbix` report. They must be loaded and validated in Power BI Desktop before publishing.

## Prerequisites

- Power BI Desktop on a supported Windows machine. If developing the backend on Linux, use a Windows machine/VM for Desktop authoring. See [Microsoft's Desktop installation requirements](https://learn.microsoft.com/en-us/power-bi/fundamentals/desktop-get-the-desktop).
- Both backend services running, MongoDB available, and a real survey ID.
- For anonymous result charts, enough submissions to meet the backend's default minimum of five. Lower-count results are intentionally suppressed.
- Connectivity from the Desktop machine to response-service on port 8082. `localhost` means the machine executing Power Query, not necessarily the backend machine.

## 1. Confirm the API

Open `http://localhost:8082/api/v1/reports/surveys/YOUR_SURVEY_ID/summary` from the Power BI machine. Use the backend machine's reachable address if it is on another computer. The endpoint should return JSON; a missing survey returns 404.

The chosen design is:

```text
Power BI report → imported semantic model → response-service reporting APIs
                                                → own answer aggregates
                                                → survey-service invitation totals
```

No recipient emails, invitation tokens, or database credentials belong in Power Query. Backend authentication is deferred; the connector's Anonymous credential setting describes the current HTTP access method, not whether the survey itself is anonymous.

## 2. Create Power Query queries

In Desktop, select **Transform data**, then **New source → Blank query**. Use **Advanced Editor** to paste each file's contents and rename the query exactly as listed. Create them in this order:

| Query name | File | Enable load |
| --- | --- | --- |
| SurveyId | `SurveyId.pq` | No; text parameter |
| SurveySummaryRecord | `SurveySummaryRecord.pq` | No; staging record |
| SurveyQuestionsRecord | `SurveyQuestionsRecord.pq` | No; staging record |
| SurveySummary | `SurveySummary.pq` | Yes |
| Questions | `Questions.pq` | Yes |
| Distributions | `Distributions.pq` | Yes |

Replace `REPLACE_WITH_SURVEY_ID` with a real ID. The parameter can also be created through Manage Parameters as required Text with the same name.

The two staging queries use a literal `http://localhost:8082` base URL. Edit both if needed. They append paths through `RelativePath`, keeping the source address stable for refresh configuration. This follows the [Web.Contents options](https://learn.microsoft.com/en-us/powerquery-m/web-contents); it helps avoid dynamic-source issues but published refresh still needs verification in the actual environment.

Choose **Anonymous** credentials for this local, currently unprotected API. Set the source privacy level appropriately for university data (normally Organizational); do not disable privacy protections to bypass errors. HTTP failures should fail the refresh rather than turn unavailable data into zeroes.

Select **Close & Apply**. Empty/suppressed result sets retain table columns so the model can load before charts have data.

This first template loads **one survey per semantic model**. Changing SurveyId requires data refresh. A report slicer does not call a new API or change the Power Query parameter. Importing a survey catalog and all selected surveys for an interactive survey selector is a separate extension.

## 3. Configure the model

Create a one-to-many relationship:

```text
Questions[questionId]  1 → *  Distributions[questionId]
```

Use single-direction filtering from Questions to Distributions. SurveySummary has one row and can remain disconnected for summary cards. Do not relate on question text; IDs are stable, whereas wording can change.

Create these measures:

```dax
Recipients = MAX(SurveySummary[totalRecipients])
Invitations Sent = MAX(SurveySummary[sent])
Failed Deliveries = MAX(SurveySummary[failed])
Completed Invitations = MAX(SurveySummary[completedInvitations])
Pending Invitations = MAX(SurveySummary[pendingInvitations])
Submissions = MAX(SurveySummary[totalSubmissions])
Participation Rate = DIVIDE([Completed Invitations], [Recipients], 0)
Selections = SUM(Distributions[count])
Answer Percentage = DIVIDE(MAX(Distributions[percentage]), 100)
Average Rating = SELECTEDVALUE(Questions[average])
Results Notice =
    IF(
        SELECTEDVALUE(SurveySummary[resultsSuppressed], FALSE()) = TRUE(),
        "Insufficient responses — results withheld",
        "Select a question to view its results"
    )
```

Format Participation Rate and Answer Percentage as percentages; the API's percentage fields are already on a 0–100 scale, so divide by 100 first.

Average Rating is a per-question metric: do not sum or average the averages across questions. Set the question selector to single-select. Choice percentages use the count answering that question, not recipients; multiple-choice totals can exceed 100%.

## 4. Build the report page

| Visual | Fields |
| --- | --- |
| Title/status | SurveySummary title, department, status |
| Six cards | Recipients, Invitations Sent, Failed Deliveries, Completed Invitations, Submissions, Participation Rate |
| Participation bar | Completed Invitations and Pending Invitations measures |
| Question selector (single-select) | Questions text; use order for question ordering where possible |
| Choice/Yes-No bar chart | Distributions label on category axis; Selections as value; Answer Percentage as tooltip |
| Rating distribution | Distributions numericValue on numeric axis; Selections as value |
| Rating card | Average Rating |
| Question table | text, type, answeredCount, skippedCount, resultsSuppressed |
| Refresh timestamp | SurveySummary generatedAt, labelled “Data snapshot generated at” |
| Suppression notice | Results Notice and per-question suppression indicator |

Filter each question-result visual to `Questions[resultsSuppressed] = false`. Suppressed counts of zero are placeholders, not observed zeroes. When the overall questions list is empty, use the summary notice to explain why. For question types where a visual is unsuitable, leave it blank or use separate report pages/visual filters.

Do not put different question types into a single total or combine option labels across questions. Numeric rating order must use numericValue rather than text ordering. Tables/charts with zero rows should show a no-results state rather than imply a successful response count of zero.

## 5. Refresh behavior

In Desktop, use **Home → Refresh** after new responses arrive. Power Query imports snapshots; it does not implement the browser polling example in REPORTING.md. The `refreshIntervalSeconds` API field does not schedule Power BI refreshes.

Microsoft's [automatic page refresh documentation](https://learn.microsoft.com/en-us/power-bi/create-reports/desktop-automatic-page-refresh) states that Import models do not support automatic page refresh. This Web/API starter therefore **does not deliver 15-second live updates**. Refreshing a report page is not equivalent to refreshing its imported semantic model.

After publishing, configure semantic-model refresh for your Power BI license/capacity and network setup. See [data refresh guidance](https://learn.microsoft.com/en-us/power-bi/connect-data/refresh-data). Do not promise a refresh cadence without checking those settings. A future low-latency design would need a supported real-time/DirectQuery architecture; this change adds none.

## 6. Publish safely

For a backend reachable only on a local/private network, Power BI Service needs a correctly configured gateway that can reach it. Configure the Web source address and credentials, and verify Refresh now after publishing. A cloud service cannot use localhost to reach your laptop. For a gateway executing on the backend host, localhost refers to that gateway host; on another host, use a reachable backend address.

The literal source root may return 404 because the backend has no root controller. If gateway connection validation tests only the root URL, use the available skip-test-connection option for the Web source and verify the real endpoint with an actual refresh; configuration depends on the gateway/service interface. Do not expose internal backend routes or MongoDB just to make refresh work.

Use restricted workspace access. Publishing/sharing and refresh entitlements depend on your organization's Power BI licensing/capacity. No report is published by these repository files. Do not use “Publish to web” for university feedback data.

## 7. Written feedback and privacy

Written feedback is deliberately not loaded by the starter. Free text can identify respondents even when backend records contain no recipient identity. Start with aggregate charts; add the paginated text endpoint only after deciding who may read and export those answers. Do not connect Power BI directly to recipient collections or bypass backend suppression.

The backend threshold is a precaution, not a formal anonymity guarantee. Live observations, small chart buckets, multiple responses, and free text can still reveal information. Power BI imports persist copies outside MongoDB: dataset permissions, exports, refresh retention, and sharing must be considered too. If a previously imported result later becomes suppressed, consumers can still possess prior exported copies.

## Validation checklist

1. Refresh a survey with no submissions: summary loads; charts are empty or withheld.
2. Refresh an anonymous survey below the threshold: suppression notice, no answer distributions.
3. Reach the threshold and refresh: valid per-question charts appear.
4. Submit another response and refresh: counts/distributions update.
5. Confirm optional questions have their own answered/skipped totals and suppression.
6. Test YES_NO false and multiple-choice counts; verify percentages correctly.
7. Stop an upstream service: refresh fails visibly instead of silently replacing values with zero.
8. Publish only after verifying gateway access, refresh, workspace permissions, and licensing.

The M files have not been executed in Power BI in this environment. They require Desktop validation; no `.pbix` or published dashboard is claimed. Backend contracts and safeguards are documented in [REPORTING.md](../REPORTING.md).
