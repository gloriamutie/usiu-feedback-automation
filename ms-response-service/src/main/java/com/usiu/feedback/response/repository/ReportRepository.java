package com.usiu.feedback.response.repository;
import java.util.List;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;
import lombok.RequiredArgsConstructor;
@Repository
@RequiredArgsConstructor
public class ReportRepository {
    private final MongoTemplate mongo;
    public long submissions(String surveyId) {
        return mongo.getCollection("survey_responses").countDocuments(new Document("surveyId", surveyId));
    }
    // Aggregate in MongoDB: never load complete response documents or identities into reporting.
    public List<Document> counts(String surveyId, List<String> questionIds, boolean includeValues) {
        var group = new Document("questionId", "$answers.questionId");
        if (includeValues) group.append("value", "$answers.value");
        return mongo.getCollection("survey_responses").aggregate(List.of(
                new Document("$match", new Document("surveyId", surveyId)),
                new Document("$unwind", "$answers"),
                new Document("$match", new Document("answers.questionId", new Document("$in", questionIds))),
                new Document("$match", new Document("answers.value", new Document("$nin", java.util.Arrays.asList(null, "", List.of())))
                        .append("$nor", List.of(new Document("answers.value", new Document("$type", "string").append("$regex", "^\\s*$"))))),
                new Document("$group", new Document("_id", group).append("count", new Document("$sum", 1)))
        )).into(new java.util.ArrayList<>());
    }
    public List<String> text(String surveyId, String questionId, int page, int size) {
        return mongo.getCollection("survey_responses").aggregate(List.of(
                new Document("$match", new Document("surveyId", surveyId)),
                new Document("$sort", new Document("_id", 1)),
                new Document("$unwind", "$answers"),
                new Document("$match", new Document("answers.questionId", questionId)
                        .append("answers.value", new Document("$type", "string").append("$regex", "\\S"))),
                new Document("$skip", (long) page * size), new Document("$limit", size),
                new Document("$project", new Document("_id", 0).append("value", "$answers.value"))
        )).map(d -> d.getString("value")).into(new java.util.ArrayList<>());
    }
}
