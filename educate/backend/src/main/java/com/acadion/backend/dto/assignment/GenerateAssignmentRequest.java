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
public class GenerateAssignmentRequest {
    private String title;
    private String subject;
    private String notesText;
    private Integer totalQuestions;
    @Builder.Default
    private List<MarksDistributionItem> marksDistribution = new ArrayList<>();
    private String difficulty;
    private String instructions;
    private String semester;
    private String createdBy;
    private Boolean mock;
}
