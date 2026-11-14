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
public class GeneratedAssignmentResponse {
    private boolean success;
    private String paperId;
    private String title;
    private String subject;
    private int totalQuestions;
    private double totalMarks;
    @Builder.Default
    private List<MarksDistributionItem> marksDistribution = new ArrayList<>();
    @Builder.Default
    private List<GeneratedTheoryQuestionDto> questions = new ArrayList<>();
    private String instructions;
    private String sourceMode;
    private String suggestedTitle;
    private String error;
    private String errorCode;
}
