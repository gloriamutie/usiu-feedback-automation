package com.usiu.feedback.survey.model;

import java.util.List;
import lombok.Data;

@Data
public class Question {
    private String id;
    private String text;
    private QuestionType type;
    private boolean required;
    private int order;
    private List<String> options;
    private Integer minRating;
    private Integer maxRating;
}
