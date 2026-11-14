package com.acadion.backend.controller;

import com.acadion.backend.dto.assignment.*;
import com.acadion.backend.entity.QuestionPaper;
import com.acadion.backend.service.assignment.AssignmentGeneratorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.security.Principal;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/assignment-generator")
@RequiredArgsConstructor
public class AssignmentGeneratorController {

    private final AssignmentGeneratorService assignmentGeneratorService;

    /**
     * Generate theory assignment from JSON payload (Pasted notes & custom marks distribution).
     */
    @PostMapping(value = "/generate", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> generateAssignmentJson(@RequestBody(required = false) GenerateAssignmentRequest request) {
        try {
            if (request == null) {
                request = new GenerateAssignmentRequest();
            }
            GeneratedAssignmentResponse response = assignmentGeneratorService.generateAssignment(request, null);
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        } catch (Exception e) {
            log.error("Failed to generate assignment (JSON): {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", "Generation error: " + e.getMessage()));
        }
    }

    /**
     * Generate theory assignment from Multipart request with uploaded document.
     */
    @PostMapping(value = "/generate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> generateAssignmentMultipart(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestPart(value = "request", required = false) GenerateAssignmentRequest jsonPart,
            @ModelAttribute GenerateAssignmentRequest formRequest,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "subject", required = false) String subject,
            @RequestParam(value = "notesText", required = false) String notesText,
            @RequestParam(value = "totalQuestions", required = false) Integer totalQuestions,
            @RequestParam(value = "difficulty", required = false) String difficulty,
            @RequestParam(value = "instructions", required = false) String instructions,
            @RequestParam(value = "semester", required = false) String semester,
            @RequestParam(value = "createdBy", required = false) String createdBy,
            @RequestParam(value = "mock", required = false) Boolean mock
    ) {
        try {
            GenerateAssignmentRequest request = jsonPart != null ? jsonPart : (formRequest != null ? formRequest : new GenerateAssignmentRequest());

            if (title != null && !title.isBlank()) request.setTitle(title);
            if (subject != null && !subject.isBlank()) request.setSubject(subject);
            if (notesText != null && !notesText.isBlank()) request.setNotesText(notesText);
            if (totalQuestions != null) request.setTotalQuestions(totalQuestions);
            if (difficulty != null && !difficulty.isBlank()) request.setDifficulty(difficulty);
            if (instructions != null && !instructions.isBlank()) request.setInstructions(instructions);
            if (semester != null && !semester.isBlank()) request.setSemester(semester);
            if (createdBy != null && !createdBy.isBlank()) request.setCreatedBy(createdBy);
            if (mock != null) request.setMock(mock);

            GeneratedAssignmentResponse response = assignmentGeneratorService.generateAssignment(request, file);
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        } catch (Exception e) {
            log.error("Failed to generate assignment (Multipart): {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", "Generation error: " + e.getMessage()));
        }
    }

    /**
     * Extract text from uploaded document notes (PDF, DOCX, TXT).
     */
    @PostMapping(value = "/extract-notes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> extractNotes(@RequestParam("file") MultipartFile file) {
        try {
            String extracted = assignmentGeneratorService.extractNotesText(file);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "fileName", file.getOriginalFilename(),
                    "fileSize", file.getSize(),
                    "text", extracted,
                    "charCount", extracted.length()
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", e.getMessage()));
        }
    }

    /**
     * Regenerate an individual question.
     */
    @PostMapping("/regenerate-question")
    public ResponseEntity<?> regenerateQuestion(@RequestBody RegenerateTheoryQuestionRequest request) {
        try {
            GeneratedTheoryQuestionDto q = assignmentGeneratorService.regenerateQuestion(request);
            return ResponseEntity.ok(Map.of("success", true, "question", q));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        }
    }

    /**
     * Save reviewed assignment as a Draft.
     */
    @PostMapping("/draft")
    public ResponseEntity<?> saveDraft(
            @RequestBody SaveAssignmentDraftRequest request,
            @RequestParam(required = false) String teacherEmail,
            Principal principal
    ) {
        try {
            String effectiveEmail = resolveTeacherEmail(principal, teacherEmail);
            QuestionPaper draft = assignmentGeneratorService.saveDraft(request, effectiveEmail);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "paperId", draft.getPaperId(),
                    "status", draft.getPublicationStatus(),
                    "message", "Assignment draft saved successfully."
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        } catch (Exception e) {
            log.error("Failed to save assignment draft: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", e.getMessage()));
        }
    }

    /**
     * Publish an assignment for student visibility.
     */
    @PostMapping("/publish/{paperId}")
    public ResponseEntity<?> publishAssignment(
            @PathVariable String paperId,
            @RequestParam(required = false) String teacherEmail,
            Principal principal
    ) {
        try {
            String effectiveEmail = resolveTeacherEmail(principal, teacherEmail);
            QuestionPaper published = assignmentGeneratorService.publishAssignment(paperId, effectiveEmail);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "paperId", published.getPaperId(),
                    "status", published.getPublicationStatus(),
                    "message", "Assignment published successfully for students."
            ));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(Map.of("success", false, "error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", e.getMessage()));
        }
    }

    /**
     * Unpublish an assignment back to Draft.
     */
    @PostMapping("/unpublish/{paperId}")
    public ResponseEntity<?> unpublishAssignment(
            @PathVariable String paperId,
            @RequestParam(required = false) String teacherEmail,
            Principal principal
    ) {
        try {
            String effectiveEmail = resolveTeacherEmail(principal, teacherEmail);
            QuestionPaper draft = assignmentGeneratorService.unpublishAssignment(paperId, effectiveEmail);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "paperId", draft.getPaperId(),
                    "status", draft.getPublicationStatus(),
                    "message", "Assignment unpublished and reverted to draft."
            ));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(Map.of("success", false, "error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", e.getMessage()));
        }
    }

    /**
     * List assignments owned by teacher.
     */
    @GetMapping("/teacher-assignments")
    public ResponseEntity<?> getTeacherAssignments(
            @RequestParam(required = false) String teacherEmail,
            Principal principal
    ) {
        try {
            String effectiveEmail = resolveTeacherEmail(principal, teacherEmail);
            List<QuestionPaper> papers = assignmentGeneratorService.getTeacherAssignments(effectiveEmail);
            return ResponseEntity.ok(Map.of("success", true, "assignments", papers));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", e.getMessage()));
        }
    }

    /**
     * List published assignments visible to students.
     */
    @GetMapping("/student-assignments")
    public ResponseEntity<?> getStudentAssignments() {
        try {
            List<QuestionPaper> papers = assignmentGeneratorService.getStudentAssignments();
            return ResponseEntity.ok(Map.of("success", true, "assignments", papers));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", e.getMessage()));
        }
    }

    /**
     * Get assignment details by paperId.
     */
    @GetMapping("/paper/{paperId}")
    public ResponseEntity<?> getAssignmentById(
            @PathVariable String paperId,
            @RequestParam(required = false) String userEmail,
            Principal principal
    ) {
        try {
            String effectiveEmail = resolveTeacherEmail(principal, userEmail);
            QuestionPaper paper = assignmentGeneratorService.getAssignmentById(paperId, effectiveEmail, false);
            return ResponseEntity.ok(Map.of("success", true, "assignment", paper));
        } catch (SecurityException e) {
            return ResponseEntity.status(403).body(Map.of("success", false, "error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("success", false, "error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("success", false, "error", e.getMessage()));
        }
    }

    private String resolveTeacherEmail(Principal principal, String paramEmail) {
        if (principal != null && principal.getName() != null && !principal.getName().isBlank()) {
            return principal.getName().trim();
        }
        if (paramEmail != null && !paramEmail.isBlank()) {
            return paramEmail.trim();
        }
        return "teacher@acadion.edu";
    }
}
