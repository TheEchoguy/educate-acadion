package com.acadion.backend.dto.assignment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GeneratedTheoryQuestionDto {
    private String questionId;
    private Integer questionNumber;
    private String text;
    private Double marks;
    private String topic;
    private String expectedAnswerDepth;
    private String rubric;
}
