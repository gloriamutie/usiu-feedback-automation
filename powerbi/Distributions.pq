let
    Rows = List.Combine(List.Transform(SurveyQuestionsRecord[questions], (q) =>
        List.Transform(q[distribution], (b) => [
            questionId = q[questionId],
            label = if Value.Is(b[value], type logical) then (if b[value] then "Yes" else "No")
                    else Text.From(b[value], "en-US"),
            numericValue = if Value.Is(b[value], type number) then b[value] else null,
            count = b[count], percentage = b[percentage]
        ]))),
    Source = Table.FromRecords(Rows,
        {"questionId", "label", "numericValue", "count", "percentage"}, MissingField.UseNull),
    Typed = Table.TransformColumnTypes(Source, {
        {"questionId", type text}, {"label", type text}, {"numericValue", type number},
        {"count", Int64.Type}, {"percentage", type number}
    })
in
    Typed
