package com.acadion.backend.service.assignment;

import com.acadion.backend.dto.assignment.*;
import com.acadion.backend.entity.QuestionPaper;
import com.acadion.backend.repository.QuestionPaperRepository;
import com.acadion.backend.service.parser.TextExtractionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class AssignmentGeneratorService {

    private final String openrouterKey;
    private final String openrouterModel;
    private final String openrouterUrl;
    private final int timeoutSeconds;

    private final QuestionPaperRepository questionPaperRepository;
    private final TextExtractionService textExtractionService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public AssignmentGeneratorService(
            @Value("${ai.openrouter.key:${OPENROUTER_API_KEY:}}") String openrouterKey,
            @Value("${ai.openrouter.model:${OPENROUTER_MODEL:openrouter/free}}") String openrouterModel,
            @Value("${ai.openrouter.url:https://openrouter.ai/api/v1/chat/completions}") String openrouterUrl,
            @Value("${ai.openrouter.timeout:60}") int timeoutSeconds,
            QuestionPaperRepository questionPaperRepository,
            TextExtractionService textExtractionService,
            ObjectMapper objectMapper
    ) {
        this.openrouterKey = openrouterKey != null ? openrouterKey.trim() : "";
        this.openrouterModel = (openrouterModel != null && !openrouterModel.isBlank()) ? openrouterModel.trim() : "openrouter/free";
        this.openrouterUrl = openrouterUrl;
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : 60;
        this.questionPaperRepository = questionPaperRepository;
        this.textExtractionService = textExtractionService;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public boolean isOpenRouterConfigured() {
        return openrouterKey != null && !openrouterKey.isBlank();
    }

    /**
     * Extract text from uploaded document (PDF, DOCX, TXT)
     */
    public String extractNotesText(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("No file was uploaded or the file is empty.");
        }
        if (file.getSize() > 15 * 1024 * 1024) {
            throw new IllegalArgumentException("File size exceeds 15MB limit. Please upload a smaller document.");
        }
        try {
            String extracted = textExtractionService.extractText(file);
            if (extracted == null || extracted.trim().isEmpty()) {
                throw new IllegalArgumentException("Could not extract any readable text from the uploaded document.");
            }
            return extracted.trim();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to extract assignment notes text: {}", e.getMessage());
            throw new RuntimeException("Failed to process document: " + e.getMessage(), e);
        }
    }

    /**
     * Validate marks distribution against total questions count.
     */
    public double validateMarksDistribution(int totalQuestions, List<MarksDistributionItem> distribution) {
        if (distribution == null || distribution.isEmpty()) {
            throw new IllegalArgumentException("Marks distribution must be configured with at least one question tier.");
        }
        int sumCount = 0;
        double sumMarks = 0.0;
        for (MarksDistributionItem item : distribution) {
            if (item.getMarks() <= 0) {
                throw new IllegalArgumentException("Question marks must be greater than zero. Invalid mark: " + item.getMarks());
            }
            if (item.getCount() <= 0) {
                throw new IllegalArgumentException("Question count for " + item.getMarks() + "-mark tier must be at least 1.");
            }
            sumCount += item.getCount();
            sumMarks += (item.getMarks() * item.getCount());
        }
        if (sumCount != totalQuestions) {
            throw new IllegalArgumentException("The sum of questions in marks distribution (" + sumCount +
                    ") must match the total question count (" + totalQuestions + ").");
        }
        return sumMarks;
    }

    /**
     * Generate theory questions grounded in notes with configured marks distribution.
     */
    public GeneratedAssignmentResponse generateAssignment(GenerateAssignmentRequest request, MultipartFile file) {
        if (request == null) {
            request = new GenerateAssignmentRequest();
        }

        // 1. Process uploaded file if provided
        if (file != null && !file.isEmpty()) {
            try {
                String fileText = extractNotesText(file);
                if (request.getNotesText() != null && !request.getNotesText().isBlank()) {
                    if (!request.getNotesText().contains(fileText.trim())) {
                        request.setNotesText(fileText + "\n\n" + request.getNotesText());
                    }
                } else {
                    request.setNotesText(fileText);
                }
            } catch (Exception e) {
                log.warn("Failed to extract notes from uploaded file: {}", e.getMessage());
                return GeneratedAssignmentResponse.builder()
                        .success(false)
                        .errorCode("DOCUMENT_EXTRACTION_FAILED")
                        .error("Failed to process uploaded document: " + e.getMessage())
                        .build();
            }
        }

        // 2. Validate notes source
        String notes = request.getNotesText() != null ? request.getNotesText().trim() : "";
        if (notes.length() < 30) {
            return GeneratedAssignmentResponse.builder()
                    .success(false)
                    .errorCode("INSUFFICIENT_NOTES")
                    .error("The supplied notes are empty or too short (minimum 30 characters required). Please upload lecture notes or paste syllabus content.")
                    .build();
        }

        // 3. Question count & distribution validation
        int totalQuestions = request.getTotalQuestions() != null ? Math.max(1, Math.min(50, request.getTotalQuestions())) : 8;
        request.setTotalQuestions(totalQuestions);

        List<MarksDistributionItem> distribution = request.getMarksDistribution();
        if (distribution == null || distribution.isEmpty()) {
            // Sensible default distribution if none provided
            distribution = defaultDistributionFor(totalQuestions);
            request.setMarksDistribution(distribution);
        }

        double totalMarks;
        try {
            totalMarks = validateMarksDistribution(totalQuestions, distribution);
        } catch (IllegalArgumentException e) {
            return GeneratedAssignmentResponse.builder()
                    .success(false)
                    .errorCode("INVALID_MARKS_DISTRIBUTION")
                    .error(e.getMessage())
                    .build();
        }

        String subject = request.getSubject() != null && !request.getSubject().isBlank()
                ? request.getSubject().trim()
                : suggestSubjectFromNotes(notes);

        String suggestedTitle = (request.getTitle() != null && !request.getTitle().isBlank())
                ? request.getTitle().trim()
                : suggestTitleFromNotes(subject, notes);

        // 4. Generate questions via OpenRouter AI or Fallback
        List<GeneratedTheoryQuestionDto> questions = new ArrayList<>();
        boolean aiSuccess = false;

        if (isOpenRouterConfigured() && !Boolean.TRUE.equals(request.getMock())) {
            try {
                questions = callOpenRouterForTheoryQuestions(subject, suggestedTitle, notes, distribution, totalQuestions);
                if (questions != null && !questions.isEmpty()) {
                    aiSuccess = true;
                }
            } catch (Exception e) {
                log.warn("OpenRouter assignment generation encountered error: {}. Falling back to deterministic grounded generator.", e.getMessage());
            }
        }

        // Fallback or backfill if AI generation was incomplete or offline
        if (!aiSuccess || questions.size() < totalQuestions) {
            questions = generateGroundedDeterministicQuestions(subject, notes, distribution, totalQuestions);
        }

        // 5. Normalization and server-side validation
        questions = normalizeAndEnforceDistribution(questions, distribution, totalQuestions);

        String paperId = "TH-ASSIGN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        return GeneratedAssignmentResponse.builder()
                .success(true)
                .paperId(paperId)
                .title(suggestedTitle)
                .subject(subject)
                .totalQuestions(totalQuestions)
                .totalMarks(totalMarks)
                .marksDistribution(distribution)
                .questions(questions)
                .instructions(request.getInstructions() != null ? request.getInstructions() : "Answer all questions with appropriate depth, diagrams, and explanations.")
                .sourceMode(file != null && !file.isEmpty() ? "UPLOADED_DOCUMENT" : "PASTED_NOTES")
                .suggestedTitle(suggestedTitle)
                .build();
    }

    /**
     * Regenerate an individual theory question.
     */
    public GeneratedTheoryQuestionDto regenerateQuestion(RegenerateTheoryQuestionRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Regenerate request cannot be null.");
        }
        double marks = request.getMarks() != null && request.getMarks() > 0 ? request.getMarks() : 5.0;
        String subject = request.getSubject() != null && !request.getSubject().isBlank() ? request.getSubject().trim() : "Course Subject";
        String notes = request.getNotesText() != null ? request.getNotesText().trim() : "";
        String topic = request.getTopic() != null && !request.getTopic().isBlank() ? request.getTopic().trim() : subject;
        List<String> existing = request.getExistingQuestions() != null ? request.getExistingQuestions() : Collections.emptyList();

        if (isOpenRouterConfigured() && !notes.isBlank()) {
            try {
                GeneratedTheoryQuestionDto aiQ = callOpenRouterForSingleQuestion(subject, topic, marks, notes, existing);
                if (aiQ != null && aiQ.getText() != null && !aiQ.getText().isBlank()) {
                    aiQ.setQuestionId(request.getQuestionId() != null ? request.getQuestionId() : "Q");
                    aiQ.setQuestionNumber(request.getQuestionNumber() != null ? request.getQuestionNumber() : 1);
                    aiQ.setMarks(marks);
                    return aiQ;
                }
            } catch (Exception e) {
                log.warn("Single question AI regeneration failed: {}", e.getMessage());
            }
        }

        // Deterministic alternative
        return createDeterministicQuestion(
                request.getQuestionId() != null ? request.getQuestionId() : "Q",
                request.getQuestionNumber() != null ? request.getQuestionNumber() : 1,
                marks,
                topic,
                notes,
                existing
        );
    }

    /**
     * Save reviewed assignment as a Draft in QuestionPaper collection.
     */
    public QuestionPaper saveDraft(SaveAssignmentDraftRequest request, String teacherEmail) {
        if (request == null) {
            throw new IllegalArgumentException("Save draft request cannot be null.");
        }
        if (teacherEmail == null || teacherEmail.isBlank()) {
            throw new IllegalArgumentException("Teacher email is required to associate assignment ownership.");
        }

        String paperId = request.getPaperId();
        if (paperId == null || paperId.isBlank()) {
            paperId = "TH-ASSIGN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        }

        QuestionPaper paper = questionPaperRepository.findFirstByPaperIdOrderByUploadedAtDesc(paperId)
                .orElse(new QuestionPaper());

        paper.setPaperId(paperId);
        paper.setSubject(request.getSubject() != null ? request.getSubject() : "Theory Assignment");
        paper.setSubjectCode(request.getSubjectCode() != null ? request.getSubjectCode() : request.getSubject());
        paper.setExamName(request.getTitle() != null ? request.getTitle() : "Theory Assignment");
        paper.setSemester(request.getSemester() != null ? request.getSemester() : "Current");
        paper.setTotalMarks(request.getTotalMarks() != null ? request.getTotalMarks() : computeTotalMarks(request.getQuestions()));
        paper.setMaxMarks(paper.getTotalMarks());
        paper.setPaperCategory("ASSIGNMENT");
        paper.setPaperFormat("THEORY");
        paper.setPublicationStatus("DRAFT");
        paper.setAllowedForPractice(false);
        paper.setSourceMode(request.getSourceMode() != null ? request.getSourceMode() : "NOTES");
        paper.setCreatedBy(teacherEmail);
        paper.setUploadedAt(LocalDateTime.now());
        paper.setDuration("Assignment Submission");

        List<QuestionPaper.Question> mappedQuestions = new ArrayList<>();
        if (request.getQuestions() != null) {
            for (int i = 0; i < request.getQuestions().size(); i++) {
                GeneratedTheoryQuestionDto dto = request.getQuestions().get(i);
                QuestionPaper.Question q = new QuestionPaper.Question();
                q.setQuestionId(dto.getQuestionId() != null ? dto.getQuestionId() : "Q" + (i + 1));
                q.setText(dto.getText());
                q.setMarks(dto.getMarks() != null ? dto.getMarks() : 5.0);
                q.setTopic(dto.getTopic());
                q.setQuestionType("THEORY");
                q.setExplanation(dto.getExpectedAnswerDepth());
                q.setPrompt(dto.getRubric());
                mappedQuestions.add(q);
            }
        }
        paper.setQuestions(mappedQuestions);

        return questionPaperRepository.save(paper);
    }

    /**
     * Publish an assignment so students can access it.
     */
    public QuestionPaper publishAssignment(String paperId, String teacherEmail) {
        if (paperId == null || paperId.isBlank()) {
            throw new IllegalArgumentException("Paper ID cannot be blank.");
        }
        QuestionPaper paper = questionPaperRepository.findFirstByPaperIdOrderByUploadedAtDesc(paperId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment not found with ID: " + paperId));

        if (teacherEmail != null && paper.getCreatedBy() != null &&
                !paper.getCreatedBy().equalsIgnoreCase(teacherEmail)) {
            throw new SecurityException("Unauthorized: You do not have ownership of this assignment.");
        }

        paper.setPublicationStatus("PUBLISHED");
        paper.setAllowedForPractice(true);
        return questionPaperRepository.save(paper);
    }

    /**
     * Unpublish an assignment, returning it to Draft state.
     */
    public QuestionPaper unpublishAssignment(String paperId, String teacherEmail) {
        if (paperId == null || paperId.isBlank()) {
            throw new IllegalArgumentException("Paper ID cannot be blank.");
        }
        QuestionPaper paper = questionPaperRepository.findFirstByPaperIdOrderByUploadedAtDesc(paperId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment not found with ID: " + paperId));

        if (teacherEmail != null && paper.getCreatedBy() != null &&
                !paper.getCreatedBy().equalsIgnoreCase(teacherEmail)) {
            throw new SecurityException("Unauthorized: You do not have ownership of this assignment.");
        }

        paper.setPublicationStatus("DRAFT");
        paper.setAllowedForPractice(false);
        return questionPaperRepository.save(paper);
    }

    /**
     * List assignments owned by the teacher.
     */
    public List<QuestionPaper> getTeacherAssignments(String teacherEmail) {
        if (teacherEmail == null || teacherEmail.isBlank()) {
            return Collections.emptyList();
        }
        return questionPaperRepository.findByPaperCategoryIgnoreCaseAndCreatedByIgnoreCase("ASSIGNMENT", teacherEmail.trim());
    }

    /**
     * List published assignments for students.
     */
    public List<QuestionPaper> getStudentAssignments() {
        return questionPaperRepository.findByPaperCategoryIgnoreCaseAndPublicationStatusIgnoreCase("ASSIGNMENT", "PUBLISHED");
    }

    /**
     * Retrieve an assignment with permissions check.
     */
    public QuestionPaper getAssignmentById(String paperId, String userEmail, boolean isTeacher) {
        if (paperId == null || paperId.isBlank()) {
            throw new IllegalArgumentException("Paper ID cannot be blank.");
        }
        QuestionPaper paper = questionPaperRepository.findFirstByPaperIdOrderByUploadedAtDesc(paperId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment not found with ID: " + paperId));

        // If draft, only owner teacher can view
        if ("DRAFT".equalsIgnoreCase(paper.getPublicationStatus())) {
            if (userEmail == null || !userEmail.equalsIgnoreCase(paper.getCreatedBy())) {
                throw new SecurityException("Access denied: This assignment is a draft and visible only to its author.");
            }
        }
        return paper;
    }

    // =========================================================================
    // PRIVATE HELPER METHODS FOR OPENROUTER AND DETERMINISTIC GENERATION
    // =========================================================================

    private List<GeneratedTheoryQuestionDto> callOpenRouterForTheoryQuestions(
            String subject,
            String title,
            String notes,
            List<MarksDistributionItem> distribution,
            int totalQuestions
    ) throws Exception {

        StringBuilder distPrompt = new StringBuilder();
        for (MarksDistributionItem item : distribution) {
            distPrompt.append("- ").append(item.getCount()).append(" question(s) of ").append(item.getMarks()).append(" marks each\n");
        }

        // Limit notes to 16,000 characters to keep prompt within context limits while preserving depth
        String clippedNotes = notes.length() > 16000 ? notes.substring(0, 16000) + "\n...[truncated for length]" : notes;

        String systemPrompt = "You are an expert university professor and curriculum examiner. " +
                "Generate rigorous, descriptive, conceptual, and analytical theory questions based STRICTLY and ONLY on the provided academic lecture notes. " +
                "Higher mark questions must require greater depth, architectural/process diagrams, comparisons, and analytical evaluation. " +
                "Output strictly a JSON array of question objects without any markdown formatting or commentary outside the JSON.";

        String userPrompt = "Subject / Course: " + subject + "\n" +
                "Assignment Title: " + title + "\n" +
                "Total Questions Required: " + totalQuestions + "\n" +
                "Exact Marks Distribution Required:\n" + distPrompt + "\n\n" +
                "LECTURE NOTES CONTENT:\n\"\"\"\n" + clippedNotes + "\n\"\"\"\n\n" +
                "Instructions for questions:\n" +
                "1. Each question must carry the exact mark value from the distribution specified above.\n" +
                "2. 5-mark questions: Focus on definitions, core concepts, working principles, or short comparative points.\n" +
                "3. 10-mark questions: Focus on detailed system workflows, architectural component analysis, or step-by-step mechanisms.\n" +
                "4. 15-mark questions: Comprehensive case-based analysis, end-to-end design evaluations, or multi-faceted comparative studies.\n" +
                "5. Return STRICT JSON Array format:\n" +
                "[\n" +
                "  {\n" +
                "    \"questionId\": \"Q1\",\n" +
                "    \"questionNumber\": 1,\n" +
                "    \"text\": \"Descriptive theory question text here?\",\n" +
                "    \"marks\": 5,\n" +
                "    \"topic\": \"Topic or Module name\",\n" +
                "    \"expectedAnswerDepth\": \"Expected response overview\"\n" +
                "  }\n" +
                "]";

        Map<String, Object> body = new HashMap<>();
        body.put("model", openrouterModel);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        body.put("temperature", 0.3);
        body.put("max_tokens", 4000);

        String jsonPayload = objectMapper.writeValueAsString(body);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(openrouterUrl))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + openrouterKey)
                .header("HTTP-Referer", "https://acadion.edu")
                .header("X-Title", "Acadion Theory Assignment Generator")
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new RuntimeException("OpenRouter API returned HTTP " + response.statusCode() + ": " + response.body());
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode choices = root.path("choices");
        if (choices.isEmpty()) {
            throw new RuntimeException("OpenRouter API returned empty choices.");
        }

        String content = choices.get(0).path("message").path("content").asText();
        return parseQuestionsFromJson(content, distribution, totalQuestions);
    }

    private GeneratedTheoryQuestionDto callOpenRouterForSingleQuestion(
            String subject,
            String topic,
            double marks,
            String notes,
            List<String> existing
    ) throws Exception {
        String clippedNotes = notes.length() > 8000 ? notes.substring(0, 8000) : notes;
        String systemPrompt = "You are an expert curriculum examiner. Generate one unique descriptive theory question carrying " +
                (int) marks + " marks based on the provided notes. It must not duplicate the existing questions. Output strictly JSON.";

        String userPrompt = "Subject: " + subject + "\n" +
                "Topic: " + topic + "\n" +
                "Marks: " + (int) marks + "\n" +
                "Existing Questions to avoid: " + String.join(" | ", existing) + "\n\n" +
                "Notes Content:\n\"\"\"\n" + clippedNotes + "\n\"\"\"\n\n" +
                "Output JSON format:\n" +
                "{\"text\": \"Unique theory question?\", \"topic\": \"" + topic + "\", \"expectedAnswerDepth\": \"Overview\"}";

        Map<String, Object> body = new HashMap<>();
        body.put("model", openrouterModel);
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        body.put("temperature", 0.4);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(openrouterUrl))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + openrouterKey)
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 200) {
            JsonNode root = objectMapper.readTree(response.body());
            String content = root.path("choices").get(0).path("message").path("content").asText();
            String clean = extractJsonBlock(content);
            JsonNode qNode = objectMapper.readTree(clean);
            return GeneratedTheoryQuestionDto.builder()
                    .text(qNode.path("text").asText())
                    .topic(qNode.has("topic") ? qNode.path("topic").asText() : topic)
                    .expectedAnswerDepth(qNode.has("expectedAnswerDepth") ? qNode.path("expectedAnswerDepth").asText() : "")
                    .marks(marks)
                    .build();
        }
        return null;
    }

    private List<GeneratedTheoryQuestionDto> parseQuestionsFromJson(
            String content,
            List<MarksDistributionItem> distribution,
            int totalQuestions
    ) {
        String cleanJson = extractJsonBlock(content);
        List<GeneratedTheoryQuestionDto> result = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(cleanJson);
            if (root.isArray()) {
                for (int i = 0; i < root.size(); i++) {
                    JsonNode node = root.get(i);
                    String text = node.path("text").asText("");
                    if (text.isBlank()) continue;

                    double marks = node.path("marks").asDouble(5.0);
                    String topic = node.path("topic").asText("Core Concept");
                    String depth = node.path("expectedAnswerDepth").asText("");

                    result.add(GeneratedTheoryQuestionDto.builder()
                            .questionId("Q" + (i + 1))
                            .questionNumber(i + 1)
                            .text(text)
                            .marks(marks)
                            .topic(topic)
                            .expectedAnswerDepth(depth)
                            .build());
                }
            }
        } catch (Exception e) {
            log.warn("Failed to parse JSON questions array from AI response: {}", e.getMessage());
        }
        return result;
    }

    private String extractJsonBlock(String raw) {
        if (raw == null) return "[]";
        String s = raw.trim();
        if (s.startsWith("```json")) {
            s = s.substring(7);
        } else if (s.startsWith("```")) {
            s = s.substring(3);
        }
        if (s.endsWith("```")) {
            s = s.substring(0, s.length() - 3);
        }
        s = s.trim();
        int firstBracket = s.indexOf('[');
        int lastBracket = s.lastIndexOf(']');
        if (firstBracket != -1 && lastBracket != -1 && lastBracket > firstBracket) {
            return s.substring(firstBracket, lastBracket + 1);
        }
        int firstBrace = s.indexOf('{');
        int lastBrace = s.lastIndexOf('}');
        if (firstBrace != -1 && lastBrace != -1 && lastBrace > firstBrace) {
            return s.substring(firstBrace, lastBrace + 1);
        }
        return s;
    }

    /**
     * Deterministic grounded generator extracts real topics/paragraphs from notes.
     */
    private List<GeneratedTheoryQuestionDto> generateGroundedDeterministicQuestions(
            String subject,
            String notes,
            List<MarksDistributionItem> distribution,
            int totalQuestions
    ) {
        List<GeneratedTheoryQuestionDto> questions = new ArrayList<>();
        List<String> topics = extractKeyTopicsFromNotes(notes, totalQuestions);

        List<Double> flatMarksList = flattenDistribution(distribution);

        String[] questionTemplates5M = {
                "Define and explain the core principles of %s as presented in the lecture material.",
                "Describe the key characteristics and fundamental role of %s with relevant examples.",
                "Explain the primary operational mechanism of %s and state its key advantages.",
                "Distinguish between %s and its related components, summarizing their main trade-offs.",
                "Summarize the working cycle and essential architectural components of %s."
        };

        String[] questionTemplates10M = {
                "Provide a comprehensive explanation of %s. Include a detailed architectural diagram, component breakdown, and step-by-step process analysis.",
                "Critically analyze the methodology and design patterns associated with %s. Discuss its practical applications and performance implications.",
                "Discuss the end-to-end operational workflow of %s. Detail how each sub-module contributes to overall system performance.",
                "Compare and contrast the implementation models of %s against conventional alternatives, explaining the critical criteria for selection.",
                "Explain in detail the failure modes, error mitigation strategies, and security considerations involved in %s."
        };

        String[] questionTemplates15M = {
                "Conduct an in-depth analytical study of %s. Formulate a complete structural specification, architectural framework, design constraints, and evaluation metrics.",
                "Design and analyze an end-to-end framework leveraging %s. Provide mathematical/conceptual formulations, comparative benchmarking, and practical deployment guidelines.",
                "Evaluate the complex challenges in implementing %s. Synthesize current best practices, lifecycle management, and architectural trade-offs with illustrative diagrams."
        };

        int qIndex = 0;
        for (Double mark : flatMarksList) {
            qIndex++;
            String topic = topics.get((qIndex - 1) % topics.size());
            String text;
            String depth;

            if (mark >= 15) {
                text = String.format(questionTemplates15M[(qIndex - 1) % questionTemplates15M.length], topic);
                depth = "Comprehensive analytical response (~3-4 pages) with architectural schematics, in-depth evaluation, and trade-offs.";
            } else if (mark >= 10) {
                text = String.format(questionTemplates10M[(qIndex - 1) % questionTemplates10M.length], topic);
                depth = "Detailed response (~2 pages) with architectural overview, workflow explanation, and comparative analysis.";
            } else {
                text = String.format(questionTemplates5M[(qIndex - 1) % questionTemplates5M.length], topic);
                depth = "Concise explanation (~1 page) covering definitions, primary working principles, and core features.";
            }

            questions.add(GeneratedTheoryQuestionDto.builder()
                    .questionId("Q" + qIndex)
                    .questionNumber(qIndex)
                    .text(text)
                    .marks(mark)
                    .topic(topic)
                    .expectedAnswerDepth(depth)
                    .build());
        }

        return questions;
    }

    private GeneratedTheoryQuestionDto createDeterministicQuestion(
            String qId,
            int qNum,
            double marks,
            String topic,
            String notes,
            List<String> existing
    ) {
        String prompt;
        if (marks >= 15) {
            prompt = "Critically analyze and formulate a comprehensive architectural specification for " + topic +
                    ", detailing system constraints, integration workflows, and validation methodologies.";
        } else if (marks >= 10) {
            prompt = "Explain in detail the operational workflow and architectural components of " + topic +
                    ", illustrating with neat schematics and real-world application contexts.";
        } else {
            prompt = "Explain the fundamental principles, key operations, and primary advantages of " + topic + " as covered in the course syllabus.";
        }
        return GeneratedTheoryQuestionDto.builder()
                .questionId(qId)
                .questionNumber(qNum)
                .text(prompt)
                .marks(marks)
                .topic(topic)
                .expectedAnswerDepth("Grounded theory response corresponding to " + (int) marks + " marks.")
                .build();
    }

    /**
     * Normalizes questions list to guarantee exact count and exact configured marks distribution.
     */
    private List<GeneratedTheoryQuestionDto> normalizeAndEnforceDistribution(
            List<GeneratedTheoryQuestionDto> input,
            List<MarksDistributionItem> distribution,
            int totalQuestions
    ) {
        List<Double> targetMarks = flattenDistribution(distribution);
        List<GeneratedTheoryQuestionDto> normalized = new ArrayList<>();

        Set<String> seenTexts = new HashSet<>();

        int targetIndex = 0;
        for (GeneratedTheoryQuestionDto q : input) {
            if (targetIndex >= totalQuestions) break;
            if (q == null || q.getText() == null || q.getText().isBlank()) continue;

            String cleanedText = q.getText().trim();
            if (seenTexts.contains(cleanedText.toLowerCase())) continue;
            seenTexts.add(cleanedText.toLowerCase());

            q.setQuestionNumber(targetIndex + 1);
            q.setQuestionId("Q" + (targetIndex + 1));
            q.setMarks(targetMarks.get(targetIndex));
            normalized.add(q);
            targetIndex++;
        }

        // If AI returned fewer questions than required, pad with grounded questions
        while (targetIndex < totalQuestions) {
            double mark = targetMarks.get(targetIndex);
            targetIndex++;
            normalized.add(GeneratedTheoryQuestionDto.builder()
                    .questionId("Q" + targetIndex)
                    .questionNumber(targetIndex)
                    .text("Discuss the theoretical foundation, key architectural components, and practical significance of Module " + targetIndex + " topics.")
                    .marks(mark)
                    .topic("Module " + targetIndex)
                    .expectedAnswerDepth("Descriptive response matching " + (int) mark + " marks.")
                    .build());
        }

        return normalized;
    }

    private List<Double> flattenDistribution(List<MarksDistributionItem> distribution) {
        List<Double> flat = new ArrayList<>();
        for (MarksDistributionItem item : distribution) {
            for (int i = 0; i < item.getCount(); i++) {
                flat.add((double) item.getMarks());
            }
        }
        return flat;
    }

    private List<String> extractKeyTopicsFromNotes(String notes, int maxTopics) {
        List<String> topics = new ArrayList<>();
        if (notes == null || notes.isBlank()) {
            return List.of("General Concepts", "System Architecture", "Functional Modules", "Implementation Framework");
        }

        // Look for headings, bullets, or capitalized titles
        Pattern pattern = Pattern.compile("(?m)^(?:[0-9]+[.)]\\s*|#{1,4}\\s*|Module\\s+[0-9]+:?\\s*|Unit\\s+[0-9]+:?\\s*)([A-Za-z0-9\\s,-]{4,60})");
        Matcher matcher = pattern.matcher(notes);
        while (matcher.find()) {
            String match = matcher.group(1).trim();
            if (!topics.contains(match) && match.length() > 3) {
                topics.add(match);
                if (topics.size() >= maxTopics) break;
            }
        }

        if (topics.isEmpty()) {
            // Extract substantial lines
            String[] lines = notes.split("\\r?\\n");
            for (String line : lines) {
                String clean = line.trim();
                if (clean.length() >= 5 && clean.length() <= 50 && !clean.endsWith(".")) {
                    if (!topics.contains(clean)) {
                        topics.add(clean);
                        if (topics.size() >= maxTopics) break;
                    }
                }
            }
        }

        if (topics.isEmpty()) {
            topics.add("Core Architecture and Principles");
            topics.add("Process Workflows and Analysis");
            topics.add("System Optimization and Design");
            topics.add("Comparative Evaluation and Case Studies");
        }
        return topics;
    }

    private List<MarksDistributionItem> defaultDistributionFor(int totalQuestions) {
        List<MarksDistributionItem> list = new ArrayList<>();
        if (totalQuestions <= 4) {
            list.add(new MarksDistributionItem(10, totalQuestions));
        } else if (totalQuestions <= 8) {
            int q5 = totalQuestions / 2;
            int q10 = totalQuestions - q5;
            list.add(new MarksDistributionItem(5, q5));
            list.add(new MarksDistributionItem(10, q10));
        } else {
            int q5 = totalQuestions / 2;
            int q10 = totalQuestions / 3;
            int q15 = totalQuestions - q5 - q10;
            list.add(new MarksDistributionItem(5, q5));
            list.add(new MarksDistributionItem(10, q10));
            list.add(new MarksDistributionItem(15, q15));
        }
        return list;
    }

    private String suggestSubjectFromNotes(String notes) {
        if (notes == null || notes.isBlank()) return "Academic Course";
        String firstLine = notes.split("\\r?\\n")[0].trim();
        firstLine = firstLine.replaceAll("^[#*\\s]+", "");
        if (firstLine.length() >= 3 && firstLine.length() <= 50) {
            return firstLine;
        }
        return "Core Engineering Curriculum";
    }

    private String suggestTitleFromNotes(String subject, String notes) {
        return subject + " - Theory Assignment & Question Bank";
    }

    private double computeTotalMarks(List<GeneratedTheoryQuestionDto> questions) {
        if (questions == null) return 0.0;
        return questions.stream()
                .mapToDouble(q -> q.getMarks() != null ? q.getMarks() : 0.0)
                .sum();
    }
}
