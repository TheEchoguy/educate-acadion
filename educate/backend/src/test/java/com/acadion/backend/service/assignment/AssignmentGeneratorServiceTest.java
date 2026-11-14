package com.acadion.backend.service.assignment;

import com.acadion.backend.dto.assignment.*;
import com.acadion.backend.entity.QuestionPaper;
import com.acadion.backend.repository.QuestionPaperRepository;
import com.acadion.backend.service.parser.TextExtractionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AssignmentGeneratorServiceTest {

    @Mock
    private QuestionPaperRepository questionPaperRepository;

    @Mock
    private TextExtractionService textExtractionService;

    private ObjectMapper objectMapper;
    private AssignmentGeneratorService service;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        service = new AssignmentGeneratorService(
                "", // empty openrouter key for offline testing
                "openrouter/free",
                "https://openrouter.ai/api/v1/chat/completions",
                60,
                questionPaperRepository,
                textExtractionService,
                objectMapper
        );
    }

    @Test
    @DisplayName("Extraction: Valid document extracts text using TextExtractionService")
    void testExtractNotesText_Valid() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "lecture_notes.pdf", "application/pdf", "Sample PDF content".getBytes()
        );
        when(textExtractionService.extractText(file)).thenReturn("Extracted academic syllabus notes about distributed consensus.");

        String extracted = service.extractNotesText(file);
        assertEquals("Extracted academic syllabus notes about distributed consensus.", extracted);
        verify(textExtractionService, times(1)).extractText(file);
    }

    @Test
    @DisplayName("Extraction: Rejects empty or null file")
    void testExtractNotesText_NullOrEmptyRejection() {
        assertThrows(IllegalArgumentException.class, () -> service.extractNotesText(null));

        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);
        assertThrows(IllegalArgumentException.class, () -> service.extractNotesText(emptyFile));
    }

    @Test
    @DisplayName("Marks Distribution: Validates sum of counts equals total questions and computes total marks")
    void testValidateMarksDistribution_Valid() {
        List<MarksDistributionItem> dist = List.of(
                new MarksDistributionItem(5, 4),   // 20 marks
                new MarksDistributionItem(10, 3),  // 30 marks
                new MarksDistributionItem(15, 1)   // 15 marks
        );
        // Total count = 4 + 3 + 1 = 8. Total marks = 20 + 30 + 15 = 65.
        double totalMarks = service.validateMarksDistribution(8, dist);
        assertEquals(65.0, totalMarks);
    }

    @Test
    @DisplayName("Marks Distribution: Rejects distribution where sum does not equal total questions")
    void testValidateMarksDistribution_MismatchRejection() {
        List<MarksDistributionItem> dist = List.of(
                new MarksDistributionItem(5, 2),
                new MarksDistributionItem(10, 2)
        ); // sum = 4, but requested = 6
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.validateMarksDistribution(6, dist));
        assertTrue(ex.getMessage().contains("must match the total question count"));
    }

    @Test
    @DisplayName("Marks Distribution: Rejects zero or negative mark values")
    void testValidateMarksDistribution_ZeroOrNegativeMarksRejection() {
        List<MarksDistributionItem> distZero = List.of(new MarksDistributionItem(0, 5));
        assertThrows(IllegalArgumentException.class, () -> service.validateMarksDistribution(5, distZero));

        List<MarksDistributionItem> distNeg = List.of(new MarksDistributionItem(-5, 5));
        assertThrows(IllegalArgumentException.class, () -> service.validateMarksDistribution(5, distNeg));
    }

    @Test
    @DisplayName("Generation: Rejects notes that are empty or shorter than 30 characters")
    void testGenerateAssignment_InsufficientNotesRejection() {
        GenerateAssignmentRequest req = GenerateAssignmentRequest.builder()
                .subject("Operating Systems")
                .notesText("Too short notes")
                .totalQuestions(5)
                .build();

        GeneratedAssignmentResponse resp = service.generateAssignment(req, null);
        assertFalse(resp.isSuccess());
        assertEquals("INSUFFICIENT_NOTES", resp.getErrorCode());
        assertTrue(resp.getError().contains("too short"));
    }

    @Test
    @DisplayName("Generation: Deterministic grounded generator creates questions matching configured marks distribution")
    void testGenerateAssignment_DeterministicGroundedGeneration() {
        String longNotes = "Module 1: Distributed Systems Fundamentals\n" +
                "Distributed systems are composed of autonomous computing entities communicating over networks.\n" +
                "Key challenges include partial failures, concurrency, network partitions, and latency.\n" +
                "Module 2: Consensus Algorithms and Raft\n" +
                "Consensus ensures replicated state machine consistency under crash fault models.\n" +
                "Raft implements leader election, log replication, and commitment safety rules.\n" +
                "Module 3: Virtualization and Container Runtimes\n" +
                "Hypervisors partition hardware resources into isolated virtual execution environments.";

        List<MarksDistributionItem> dist = List.of(
                new MarksDistributionItem(5, 2),
                new MarksDistributionItem(10, 2),
                new MarksDistributionItem(15, 1)
        ); // Total = 5 questions, 45 marks

        GenerateAssignmentRequest req = GenerateAssignmentRequest.builder()
                .subject("Distributed Systems")
                .notesText(longNotes)
                .totalQuestions(5)
                .marksDistribution(dist)
                .createdBy("teacher@acadion.edu")
                .mock(true)
                .build();

        GeneratedAssignmentResponse resp = service.generateAssignment(req, null);

        assertTrue(resp.isSuccess());
        assertNotNull(resp.getPaperId());
        assertTrue(resp.getPaperId().startsWith("TH-ASSIGN-"));
        assertEquals(5, resp.getQuestions().size());
        assertEquals(45.0, resp.getTotalMarks());

        // Verify marks distribution matches exactly
        long count5M = resp.getQuestions().stream().filter(q -> q.getMarks() == 5.0).count();
        long count10M = resp.getQuestions().stream().filter(q -> q.getMarks() == 10.0).count();
        long count15M = resp.getQuestions().stream().filter(q -> q.getMarks() == 15.0).count();

        assertEquals(2, count5M);
        assertEquals(2, count10M);
        assertEquals(1, count15M);

        // Verify no duplicate questions
        Set<String> uniqueTexts = new HashSet<>();
        for (GeneratedTheoryQuestionDto q : resp.getQuestions()) {
            assertNotNull(q.getText());
            assertFalse(uniqueTexts.contains(q.getText().toLowerCase()));
            uniqueTexts.add(q.getText().toLowerCase());
        }
    }

    @Test
    @DisplayName("Regenerate Question: Generates alternative theory question for target mark value")
    void testRegenerateQuestion() {
        RegenerateTheoryQuestionRequest req = RegenerateTheoryQuestionRequest.builder()
                .questionId("Q3")
                .questionNumber(3)
                .marks(10.0)
                .subject("Computer Networks")
                .topic("TCP Congestion Control")
                .notesText("TCP congestion control uses slow start, congestion avoidance, fast retransmit, and fast recovery.")
                .existingQuestions(List.of("Existing question about TCP"))
                .build();

        GeneratedTheoryQuestionDto regenerated = service.regenerateQuestion(req);

        assertNotNull(regenerated);
        assertEquals("Q3", regenerated.getQuestionId());
        assertEquals(3, regenerated.getQuestionNumber());
        assertEquals(10.0, regenerated.getMarks());
        assertNotNull(regenerated.getText());
        assertTrue(regenerated.getText().contains("TCP Congestion Control"));
    }

    @Test
    @DisplayName("Draft Persistence: Saves assignment as DRAFT with teacher ownership")
    void testSaveDraft_OwnershipAndStatus() {
        SaveAssignmentDraftRequest req = SaveAssignmentDraftRequest.builder()
                .title("Cloud Computing Theory Assignment 1")
                .subject("Cloud Computing")
                .totalMarks(50.0)
                .questions(List.of(
                        GeneratedTheoryQuestionDto.builder()
                                .questionId("Q1")
                                .questionNumber(1)
                                .text("Explain virtualization hypervisors.")
                                .marks(10.0)
                                .topic("Virtualization")
                                .build()
                ))
                .build();

        when(questionPaperRepository.save(any(QuestionPaper.class))).thenAnswer(invocation -> invocation.getArgument(0));

        QuestionPaper saved = service.saveDraft(req, "faculty.cs@acadion.edu");

        assertNotNull(saved);
        assertEquals("ASSIGNMENT", saved.getPaperCategory());
        assertEquals("THEORY", saved.getPaperFormat());
        assertEquals("DRAFT", saved.getPublicationStatus());
        assertFalse(saved.getAllowedForPractice());
        assertEquals("faculty.cs@acadion.edu", saved.getCreatedBy());
        assertEquals(1, saved.getQuestions().size());
        verify(questionPaperRepository, times(1)).save(any(QuestionPaper.class));
    }

    @Test
    @DisplayName("Publishing: Successfully publishes assignment and rejects unauthorized teacher")
    void testPublishAssignment_SuccessAndOwnershipEnforcement() {
        QuestionPaper paper = QuestionPaper.builder()
                .paperId("TH-ASSIGN-ABC12345")
                .createdBy("faculty.cs@acadion.edu")
                .publicationStatus("DRAFT")
                .allowedForPractice(false)
                .build();

        when(questionPaperRepository.findFirstByPaperIdOrderByUploadedAtDesc("TH-ASSIGN-ABC12345"))
                .thenReturn(Optional.of(paper));
        when(questionPaperRepository.save(any(QuestionPaper.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Authorized publish
        QuestionPaper published = service.publishAssignment("TH-ASSIGN-ABC12345", "faculty.cs@acadion.edu");
        assertEquals("PUBLISHED", published.getPublicationStatus());
        assertTrue(published.getAllowedForPractice());

        // Unauthorized teacher attempt
        assertThrows(SecurityException.class, () ->
                service.publishAssignment("TH-ASSIGN-ABC12345", "attacker@other.edu"));
    }

    @Test
    @DisplayName("Unpublishing: Successfully unpublishes and reverts to DRAFT")
    void testUnpublishAssignment() {
        QuestionPaper paper = QuestionPaper.builder()
                .paperId("TH-ASSIGN-XYZ999")
                .createdBy("faculty.cs@acadion.edu")
                .publicationStatus("PUBLISHED")
                .allowedForPractice(true)
                .build();

        when(questionPaperRepository.findFirstByPaperIdOrderByUploadedAtDesc("TH-ASSIGN-XYZ999"))
                .thenReturn(Optional.of(paper));
        when(questionPaperRepository.save(any(QuestionPaper.class))).thenAnswer(invocation -> invocation.getArgument(0));

        QuestionPaper unpublished = service.unpublishAssignment("TH-ASSIGN-XYZ999", "faculty.cs@acadion.edu");
        assertEquals("DRAFT", unpublished.getPublicationStatus());
        assertFalse(unpublished.getAllowedForPractice());
    }

    @Test
    @DisplayName("Draft Privacy: Student cannot access draft assignment created by teacher")
    void testGetAssignmentById_DraftPrivacy() {
        QuestionPaper draftPaper = QuestionPaper.builder()
                .paperId("TH-ASSIGN-SECRET")
                .createdBy("faculty.cs@acadion.edu")
                .publicationStatus("DRAFT")
                .build();

        when(questionPaperRepository.findFirstByPaperIdOrderByUploadedAtDesc("TH-ASSIGN-SECRET"))
                .thenReturn(Optional.of(draftPaper));

        // Owner teacher can view
        QuestionPaper viewedByOwner = service.getAssignmentById("TH-ASSIGN-SECRET", "faculty.cs@acadion.edu", true);
        assertNotNull(viewedByOwner);

        // Student or other user cannot view draft
        assertThrows(SecurityException.class, () ->
                service.getAssignmentById("TH-ASSIGN-SECRET", "student01@acadion.edu", false));
    }
}
