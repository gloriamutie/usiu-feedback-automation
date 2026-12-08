package com.usiu.feedback.survey.model;

import java.util.Set;
import java.util.stream.StreamSupport;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import static org.assertj.core.api.Assertions.*;

class SurveyRecipientMappingTest {
    private MongoMappingContext context() throws Exception {
        var context = new MongoMappingContext();
        context.setSimpleTypeHolder(MongoCustomConversions.create(adapter -> {}).getSimpleTypeHolder());
        context.setInitialEntitySet(Set.of(SurveyRecipient.class, Survey.class));
        context.afterPropertiesSet();
        return context;
    }

    @Test void mapsSeparateCollectionAndOnlyPersistsHashedToken() throws Exception {
        var context = context();
        assertThat(context.getRequiredPersistentEntity(SurveyRecipient.class).getCollection()).isEqualTo("survey_recipients");
        var converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.afterPropertiesSet();
        var recipient = new SurveyRecipient();
        recipient.setSurveyId("survey-1");
        recipient.setEmail("a@usiu.ac.ke");
        recipient.setTokenHash("a".repeat(64));
        var document = new Document();
        converter.write(recipient, document);
        assertThat(document).containsEntry("surveyId", "survey-1").containsEntry("tokenHash", "a".repeat(64));
        assertThat(document).doesNotContainKeys("rawToken", "token", "survey");
        var survey = new Document();
        converter.write(new Survey(), survey);
        assertThat(survey).doesNotContainKeys("recipients", "surveyRecipients");
    }

    @Test void resolvesSurveyIndexAndTwoUniqueIndexes() throws Exception {
        var indexes = new MongoPersistentEntityIndexResolver(context()).resolveIndexFor(SurveyRecipient.class);
        var definitions = StreamSupport.stream(indexes.spliterator(), false).toList();
        assertThat(definitions).hasSize(3);
        var survey = definitions.stream().filter(i -> i.getIndexKeys().equals(new Document("surveyId", 1))).findFirst().orElseThrow();
        assertThat(survey.getIndexOptions().getBoolean("unique", false)).isFalse();
        var surveyEmail = definitions.stream().filter(i -> i.getIndexKeys().equals(new Document("surveyId", 1).append("email", 1)))
                .findFirst().orElseThrow();
        assertThat(surveyEmail.getIndexOptions().getBoolean("unique")).isTrue();
        var hash = definitions.stream().filter(i -> i.getIndexKeys().equals(new Document("tokenHash", 1))).findFirst().orElseThrow();
        assertThat(hash.getIndexOptions().getBoolean("unique")).isTrue();
    }
}
