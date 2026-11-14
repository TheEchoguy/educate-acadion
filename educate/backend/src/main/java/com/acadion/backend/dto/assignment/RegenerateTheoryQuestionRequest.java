package com.acadion.backend.dto.assignment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegenerateTheoryQuestionRequest {
    private String questionId;
    private Integer questionNumber;
    private Double marks;
    private String subject;
    private String topic;
    private String notesText;
    @Builder.Default
    private List<String> existingQuestions = new ArrayList<>();
}
