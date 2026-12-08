let
    Fields = {"questionId", "text", "type", "order", "resultsSuppressed", "answeredCount",
              "skippedCount", "average", "minimum", "maximum", "unrecognizedAnswerCount"},
    Source = Table.FromRecords(
        List.Transform(SurveyQuestionsRecord[questions], each Record.SelectFields(_, Fields, MissingField.UseNull)),
        Fields, MissingField.UseNull),
    Typed = Table.TransformColumnTypes(Source, {
        {"questionId", type text}, {"text", type text}, {"type", type text}, {"order", Int64.Type},
        {"resultsSuppressed", type logical}, {"answeredCount", Int64.Type}, {"skippedCount", Int64.Type},
        {"average", type number}, {"minimum", type number}, {"maximum", type number},
        {"unrecognizedAnswerCount", Int64.Type}
    })
in
    Typed
