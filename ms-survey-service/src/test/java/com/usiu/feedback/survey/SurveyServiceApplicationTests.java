package com.usiu.feedback.survey;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.Environment;
import org.springframework.data.mongodb.core.MongoTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class SurveyServiceApplicationTests {

    @Test
    void contextLoadsWithServiceConfiguration() {
        // Boot 4's SpringExtension requires JUnit 6; bootstrap directly for JUnit 5.
        try (var context = new SpringApplicationBuilder(SurveyServiceApplication.class)
                .web(WebApplicationType.NONE)
                .run("--spring.data.mongodb.auto-index-creation=false")) {
            var environment = context.getBean(Environment.class);
            assertThat(environment.getProperty("spring.application.name")).isEqualTo("ms-survey-service");
            assertThat(environment.getProperty("server.port", Integer.class)).isEqualTo(8081);
            // Reading the configured database name performs no MongoDB network operation.
            var mongoTemplate = context.getBean(MongoTemplate.class);
            assertThat(mongoTemplate.getDb().getName()).isEqualTo("feedback_surveys");
        }
    }
}
