let
    // Keep the base URL literal. Change it to the API address reachable from Desktop/gateway.
    Source = Json.Document(Web.Contents("http://localhost:8082", [
        RelativePath = "api/v1/reports/surveys/" & Uri.EscapeDataString(SurveyId) & "/questions",
        Headers = [Accept = "application/json"],
        Timeout = #duration(0, 0, 0, 30)
    ]))
in
    Source
