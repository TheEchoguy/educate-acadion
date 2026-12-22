package com.acadion.backend.service.parser;

import com.acadion.backend.entity.QuestionPaper;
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
import java.util.*;

/**
 * Dedicated parser service for Standalone Teaching Tools -> Question Papers & Evaluation Studio.
 * Completely isolated from ClassroomPaperParserService / AiModelParserService so that
 * Classroom IA Marks Ingestion remains untouched.
 */
@Slf4j
@Service
public class StandaloneQuestionPaperParserService {

    private final String pythonStandaloneUrl;
    private final String openrouterKey;
    private final String openrouterModel;
    private final GeminiParserService geminiParserService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public StandaloneQuestionPaperParserService(
            @Value("${ai.python.standalone.url:http://127.0.0.1:5000/api/ai/standalone/parse-text}") String pythonStandaloneUrl,
            @Value("${ai.openrouter.key:}") String openrouterKey,
            @Value("${ai.openrouter.model:openrouter/free}") String openrouterModel,
            GeminiParserService geminiParserService,
            ObjectMapper objectMapper
    ) {
        this.pythonStandaloneUrl = pythonStandaloneUrl;
        this.openrouterKey = openrouterKey;
        this.openrouterModel = openrouterModel;
        this.geminiParserService = geminiParserService;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public ParsedPaperResult parseStandalonePaper(MultipartFile file, String extractedText) {
        ParsedPaperResult result = null;

        // 1. Primary: Python standalone extractor microservice (isolated endpoint)
        if (extractedText != null && !extractedText.isBlank()) {
            result = tryPythonStandaloneService(extractedText);
            if (result != null && result.getQuestions() != null && !result.getQuestions().isEmpty()) {
                log.info("Standalone extractor (Python) parsed {} questions.", result.getQuestions().size());
                ensureDynamicMaxMarks(result);
                return result;
            }
        }

        // 2. Fallback: Direct OpenRouter LLM call with generic zero-hardcode prompt
        if (extractedText != null && !extractedText.isBlank()) {
            result = tryDirectOpenRouter(extractedText);
            if (result != null && result.getQuestions() != null && !result.getQuestions().isEmpty()) {
                log.info("Standalone extractor (OpenRouter) parsed {} questions.", result.getQuestions().size());
                ensureDynamicMaxMarks(result);
                return result;
            }
        }

        // 3. Multimodal Fallback: Gemini Vision/PDF if text extraction was empty or ambiguous
        if (file != null && geminiParserService != null && geminiParserService.isAvailable()) {
            result = geminiParserService.parseWithGemini(file, extractedText != null ? extractedText : "");
            if (result != null && result.getQuestions() != null && !result.getQuestions().isEmpty()) {
                log.info("Standalone extractor (Gemini Multimodal) parsed {} questions.", result.getQuestions().size());
                ensureDynamicMaxMarks(result);
                return result;
            }
        }

        // 4. Empty result with blank metadata (no hardcoded defaults)
        return ParsedPaperResult.builder()
                .metadata(new ParsedMetadata())
                .questions(new ArrayList<>())
                .warnings(new ArrayList<>(List.of("Unable to extract questions automatically.")))
                .build();
    }

    private ParsedPaperResult tryPythonStandaloneService(String text) {
        try {
            String requestJson = objectMapper.writeValueAsString(Map.of("text", text));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(pythonStandaloneUrl))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(45))
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                JsonNode root = objectMapper.readTree(response.body());
                return mapJsonToParsedResult(root);
            } else {
                log.debug("Python standalone endpoint returned status {}", response.statusCode());
            }
        } catch (Exception e) {
            log.debug("Python standalone endpoint unavailable ({}). Falling back to direct LLM.", e.getMessage());
        }
        return null;
    }

    private ParsedPaperResult tryDirectOpenRouter(String extractedText) {
        if (openrouterKey == null || openrouterKey.isBlank()) {
            return null;
        }
        try {
            String prompt = """
                    You are a generic academic examination paper parser.
                    Extract the header metadata and ALL questions/sub-questions from the document text below.

                    RULES:
                    1. Do NOT invent or assume any value not present in the document. Use null when missing.
                    2. Metadata:
                       - "subject": Course / Subject Title from header labels. null if missing.
                       - "subjectCode": Alphanumeric Course / Subject Code from header labels. null if missing.
                       - "semester": Normalized integer string "1"-"8" (convert Roman numerals like VI -> "6", ordinals like 7th -> "7"). null if missing.
                       - "examName": Exact exam title from header. null if missing.
                       - "internalNo": 1/2/3 for IA-1/2/3, 4 for SEE/End-Sem, else null.
                       - "maxMarks": Numeric value from header label (Max Marks / Total Marks). null if missing.
                    3. Questions:
                       - Extract EVERY question and sub-question. Do NOT skip any leading or intermediate question.
                       - Keep Roman sub-items like (i), (ii) inside their parent sub-question text.
                       - Extract exact marks for each sub-question (do NOT assume 10M; do NOT confuse Bloom's Level L or CO with Marks M).
                       - If explicit OR separators group main questions (e.g. Q1 OR Q2), set "groupName": "Q1 OR Q2", and mark the alternative parent with "optionalQuestion": true and "optionalWith": "Q1".
                       - Set "section" ONLY from actual section/part/module headers or CO tags in the paper.
                       - For "topic", generate a clean, grammatically valid 3 to 6 word concept title derived strictly from the question text.

                    Return ONLY pure raw JSON (no markdown fences):
                    {
                      "metadata": {
                        "collegeName": null,
                        "subject": null,
                        "subjectCode": null,
                        "examName": null,
                        "semester": null,
                        "date": null,
                        "duration": null,
                        "maxMarks": null,
                        "internalNo": null
                      },
                      "questions": [
                        {
                          "questionId": "Q1(a)",
                          "parentQuestion": "Q1",
                          "text": "Full question text",
                          "marks": 10.0,
                          "questionType": "THEORY",
                          "section": null,
                          "groupName": null,
                          "optionalQuestion": false,
                          "optionalWith": null,
                          "maxAttempt": 1,
                          "topic": "Clean 3-6 Word Topic",
                          "options": []
                        }
                      ]
                    }

                    DOCUMENT TEXT:
                    \"\"\"%s\"\"\"
                    """.formatted(extractedText.length() > 10000 ? extractedText.substring(0, 10000) : extractedText);

            String requestBody = objectMapper.writeValueAsString(Map.of(
                    "model", openrouterModel,
                    "messages", List.of(Map.of("role", "user", "content", prompt)),
                    "temperature", 0.0
            ));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://openrouter.ai/api/v1/chat/completions"))
                    .header("Authorization", "Bearer " + openrouterKey)
                    .header("Content-Type", "application/json")
                    .header("HTTP-Referer", "http://localhost:8080")
                    .header("X-Title", "Acadion")
                    .timeout(Duration.ofSeconds(60))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("OpenRouter standalone parse failed with status {}", response.statusCode());
                return null;
            }

            JsonNode root = objectMapper.readTree(response.body());
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) return null;

            String content = choices.get(0).path("message").path("content").asText("").trim();
            if (content.isBlank()) return null;
            if (content.startsWith("```")) {
                content = content.replaceAll("^```(?:json)?\\s*", "").replaceAll("\\s*```$", "").trim();
            }

            JsonNode parsedJson = objectMapper.readTree(content);
            return mapJsonToParsedResult(parsedJson);
        } catch (Exception e) {
            log.warn("Direct OpenRouter standalone parse error: {}", e.getMessage());
            return null;
        }
    }

    private ParsedPaperResult mapJsonToParsedResult(JsonNode root) {
        ParsedMetadata meta = new ParsedMetadata();
        JsonNode mNode = root.path("metadata");
        if (mNode.isObject()) {
            meta.setCollegeName(nullableText(mNode, "collegeName"));
            meta.setSubject(nullableText(mNode, "subject"));
            meta.setSubjectCode(nullableText(mNode, "subjectCode"));
            meta.setExamName(nullableText(mNode, "examName"));
            meta.setSemester(normalizeSemester(nullableText(mNode, "semester")));
            meta.setDate(nullableText(mNode, "date"));
            meta.setDuration(nullableText(mNode, "duration"));
            if (mNode.has("maxMarks") && !mNode.path("maxMarks").isNull() && mNode.path("maxMarks").isNumber()) {
                meta.setMaxMarks(mNode.path("maxMarks").asDouble());
            }
            if (mNode.has("internalNo") && !mNode.path("internalNo").isNull() && mNode.path("internalNo").isNumber()) {
                meta.setInternalNo(mNode.path("internalNo").asInt());
            }
        }

        List<QuestionPaper.Question> questions = new ArrayList<>();
        JsonNode qArray = root.path("questions");
        if (qArray.isArray()) {
            for (JsonNode qNode : qArray) {
                List<String> options = new ArrayList<>();
                JsonNode optArray = qNode.path("options");
                if (optArray.isArray()) {
                    for (JsonNode o : optArray) {
                        if (o.isObject() && o.has("text")) {
                            String k = nullableText(o, "key");
                            options.add(k != null ? k + ") " + o.path("text").asText() : o.path("text").asText());
                        } else {
                            options.add(o.asText());
                        }
                    }
                }

                String qType = nullableText(qNode, "questionType");
                if (qType == null) {
                    qType = options.size() >= 2 ? "MCQ" : "THEORY";
                }

                String textPrompt = nullableText(qNode, "prompt");
                if (textPrompt == null) textPrompt = nullableText(qNode, "text");
                if (textPrompt == null || textPrompt.isBlank()) continue;

                Double marks = null;
                if (qNode.has("marks") && !qNode.path("marks").isNull() && qNode.path("marks").isNumber()) {
                    marks = qNode.path("marks").asDouble();
                }

                String correct = nullableText(qNode, "correctOption");
                if (correct == null) correct = nullableText(qNode, "correctAnswer");

                Integer moduleNum = (qNode.has("module") && !qNode.path("module").isNull() && qNode.path("module").isNumber())
                        ? qNode.path("module").asInt()
                        : null;

                QuestionPaper.Question q = QuestionPaper.Question.builder()
                        .questionId(Optional.ofNullable(nullableText(qNode, "questionId")).orElse("Q" + (questions.size() + 1)))
                        .text(textPrompt)
                        .prompt(textPrompt)
                        .marks(marks)
                        .section(nullableText(qNode, "section"))
                        .questionType(qType)
                        .parentQuestion(nullableText(qNode, "parentQuestion"))
                        .groupName(nullableText(qNode, "groupName"))
                        .optionalQuestion(qNode.has("optionalQuestion") && qNode.path("optionalQuestion").asBoolean(false))
                        .optionalWith(nullableText(qNode, "optionalWith"))
                        .maxAttempt(qNode.has("maxAttempt") && qNode.path("maxAttempt").isNumber() ? qNode.path("maxAttempt").asInt(1) : 1)
                        .topic(nullableText(qNode, "topic"))
                        .imageUrl(nullableText(qNode, "imageUrl"))
                        .options(options)
                        .correctAnswer(correct)
                        .correctOption(correct)
                        .explanation(nullableText(qNode, "explanation"))
                        .module(moduleNum)
                        .build();

                questions.add(q);
            }
        }

        return ParsedPaperResult.builder()
                .metadata(meta)
                .questions(questions)
                .warnings(new ArrayList<>())
                .build();
    }

    private void ensureDynamicMaxMarks(ParsedPaperResult result) {
        if (result == null) return;
        ParsedMetadata meta = result.getMetadata() != null ? result.getMetadata() : new ParsedMetadata();
        if (meta.getMaxMarks() == null || meta.getMaxMarks() <= 0) {
            double computed = calculateEffectiveMarks(result.getQuestions());
            if (computed > 0) {
                meta.setMaxMarks(computed);
            }
        }
        result.setMetadata(meta);
    }

    /**
     * Dynamically sums marks:
     * - For each choice group (e.g. 'Q1 OR Q2'), groups by parentQuestion and takes the max parent total.
     * - Adds all mandatory (ungrouped) question marks.
     */
    public double calculateEffectiveMarks(List<QuestionPaper.Question> questions) {
        if (questions == null || questions.isEmpty()) return 0.0;
        double total = 0.0;
        Map<String, Map<String, Double>> grouped = new LinkedHashMap<>();

        for (QuestionPaper.Question q : questions) {
            double m = q.getMarks() != null ? q.getMarks() : 0.0;
            String grp = q.getGroupName();
            if (grp == null || grp.isBlank()) {
                total += m;
            } else {
                String parent = (q.getParentQuestion() != null && !q.getParentQuestion().isBlank())
                        ? q.getParentQuestion()
                        : (q.getQuestionId() != null ? q.getQuestionId() : "");
                grouped.computeIfAbsent(grp, k -> new LinkedHashMap<>())
                        .merge(parent, m, Double::sum);
            }
        }

        for (Map<String, Double> parentTotals : grouped.values()) {
            double groupMax = parentTotals.values().stream()
                    .mapToDouble(Double::doubleValue)
                    .max()
                    .orElse(0.0);
            total += groupMax;
        }
        return Math.round(total * 100.0) / 100.0;
    }

    private String nullableText(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.path(field).isNull()) {
            return null;
        }
        String val = node.path(field).asText("").trim();
        return val.isEmpty() || "null".equalsIgnoreCase(val) ? null : val;
    }

    private String normalizeSemester(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim().toUpperCase();
        Map<String, String> romans = new LinkedHashMap<>();
        romans.put("VIII", "8");
        romans.put("VII", "7");
        romans.put("VI", "6");
        romans.put("IV", "4");
        romans.put("III", "3");
        romans.put("II", "2");
        romans.put("V", "5");
        romans.put("I", "1");
        for (Map.Entry<String, String> e : romans.entrySet()) {
            if (s.matches(".*\\b" + e.getKey() + "\\b.*")) {
                return e.getValue();
            }
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b([1-8])\\b").matcher(s);
        return m.find() ? m.group(1) : null;
    }
}
