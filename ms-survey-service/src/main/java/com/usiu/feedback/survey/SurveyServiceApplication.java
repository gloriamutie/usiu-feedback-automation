package com.usiu.feedback.survey;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class SurveyServiceApplication {

    public static void main(String[] args) {

        SpringApplication.run(SurveyServiceApplication.class, args);
    }
}

//docker compose --profile mail ps mailpit - status
// docker compose --profile mail up -d --wait mailpit

// isaacoteyo@jkuat.ac.ke
