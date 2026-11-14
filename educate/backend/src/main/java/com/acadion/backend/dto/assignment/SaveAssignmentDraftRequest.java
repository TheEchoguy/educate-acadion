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
public class SaveAssignmentDraftRequest {
    private String paperId;
    private String title;
    private String subject;
    private String subjectCode;
    private String semester;
    private Double totalMarks;
    private String instructions;
    private String sourceMode;
    @Builder.Default
    private List<GeneratedTheoryQuestionDto> questions = new ArrayList<>();
}
