let
    Source = Table.FromRecords({SurveySummaryRecord}),
    Typed = Table.TransformColumnTypes(Source, {
        {"surveyId", type text}, {"title", type text}, {"status", type text},
        {"totalRecipients", Int64.Type}, {"sent", Int64.Type}, {"failed", Int64.Type},
        {"pendingDelivery", Int64.Type}, {"completedInvitations", Int64.Type},
        {"pendingInvitations", Int64.Type}, {"totalSubmissions", Int64.Type},
        {"participationPercentage", type number}, {"resultsSuppressed", type logical},
        {"minimumResponses", Int64.Type}, {"generatedAt", type datetimezone}
    })
in
    Typed
