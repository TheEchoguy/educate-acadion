import React, { useState, useEffect, useRef } from "react";
import { useNavigate } from "react-router-dom";
import {
  FileText,
  Upload,
  Sparkles,
  Download,
  AlertCircle,
  CheckCircle2,
  RefreshCw,
  Plus,
  Trash2,
  Edit3,
  Send,
  Eye,
  ArrowLeft,
  BookOpen,
  Sliders,
  Layers,
  FileCheck,
  ChevronDown,
  ChevronUp,
  HelpCircle,
  Share2,
} from "lucide-react";
import Navbar from "../../components/Navbar";
import {
  generateAssignment,
  extractNotesText,
  regenerateTheoryQuestion,
  saveAssignmentDraft,
  publishAssignment,
  unpublishAssignment,
  getTeacherAssignments,
} from "../../services/assignmentService";
import { downloadAssignmentPdf } from "../../utils/assignmentPdfGenerator";
import "./AssignmentGenerator.css";

const DEFAULT_DISTRIBUTION = [
  { marks: 5, count: 4 },
  { marks: 10, count: 3 },
  { marks: 15, count: 1 },
];

export default function AssignmentGenerator() {
  const navigate = useNavigate();

  // Mode: "CREATE", "REVIEW", "HISTORY"
  const [viewMode, setViewMode] = useState("CREATE");

  // Form State
  const [title, setTitle] = useState("");
  const [subject, setSubject] = useState("");
  const [semester, setSemester] = useState("5th Sem");
  const [instructions, setInstructions] = useState(
    "Answer all questions in sequential order with neat diagrams and point-wise explanations."
  );

  // Content Source
  const [sourceType, setSourceType] = useState("file"); // "file" | "text"
  const [notesText, setNotesText] = useState("");
  const [uploadedFile, setUploadedFile] = useState(null);
  const [isExtractingFile, setIsExtractingFile] = useState(false);
  const [extractedCharCount, setExtractedCharCount] = useState(0);

  // Marks Distribution Configuration
  const [totalQuestions, setTotalQuestions] = useState(8);
  const [marksDistribution, setMarksDistribution] = useState(DEFAULT_DISTRIBUTION);
  const [customMarkInput, setCustomMarkInput] = useState("");

  // Generation & Review State
  const [isGenerating, setIsGenerating] = useState(false);
  const [generationError, setGenerationError] = useState(null);
  const [currentAssignment, setCurrentAssignment] = useState(null);
  const [regeneratingIndex, setRegeneratingIndex] = useState(null);
  const [statusMessage, setStatusMessage] = useState(null);

  // History State
  const [savedAssignments, setSavedAssignments] = useState([]);
  const [isLoadingHistory, setIsLoadingHistory] = useState(false);

  const fileInputRef = useRef(null);

  // Calculate current sum of questions in distribution
  const sumConfiguredQuestions = marksDistribution.reduce((acc, curr) => acc + (Number(curr.count) || 0), 0);
  const totalAssignmentMarks = marksDistribution.reduce(
    (acc, curr) => acc + (Number(curr.marks) || 0) * (Number(curr.count) || 0),
    0
  );
  const isDistributionValid = sumConfiguredQuestions === Number(totalQuestions) && totalQuestions > 0;

  // Load teacher's saved assignments on mount
  useEffect(() => {
    loadTeacherHistory();
  }, []);

  const loadTeacherHistory = async () => {
    setIsLoadingHistory(true);
    try {
      const email = sessionStorage.getItem("userEmail") || localStorage.getItem("userEmail") || "";
      const res = await getTeacherAssignments(email);
      if (res.success && res.assignments) {
        setSavedAssignments(res.assignments);
      }
    } catch (err) {
      console.warn("Could not load history:", err);
    } finally {
      setIsLoadingHistory(false);
    }
  };

  // Handle File Upload
  const handleFileChange = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;

    setUploadedFile(file);
    setGenerationError(null);
    setIsExtractingFile(true);

    try {
      const result = await extractNotesText(file);
      if (result.success && result.text) {
        setExtractedCharCount(result.charCount || result.text.length);
        if (!notesText.trim()) {
          setNotesText(result.text);
        }
        if (!subject.trim()) {
          const cleanName = file.name.replace(/\.[^/.]+$/, "").replace(/[-_]/g, " ");
          setSubject(cleanName.substring(0, 40));
        }
      }
    } catch (err) {
      setGenerationError(err.response?.data?.error || "Failed to extract text from file.");
    } finally {
      setIsExtractingFile(false);
    }
  };

  const handleRemoveFile = () => {
    setUploadedFile(null);
    setExtractedCharCount(0);
    if (fileInputRef.current) fileInputRef.current.value = "";
  };

  // Adjust distribution count for a given mark tier
  const handleUpdateTierCount = (markValue, newCount) => {
    const parsed = Math.max(0, parseInt(newCount, 10) || 0);
    setMarksDistribution((prev) =>
      prev.map((item) => (item.marks === markValue ? { ...item, count: parsed } : item))
    );
  };

  // Add custom mark category
  const handleAddCustomTier = () => {
    const markVal = parseInt(customMarkInput, 10);
    if (!markVal || markVal <= 0) return;
    if (marksDistribution.some((item) => item.marks === markVal)) {
      setGenerationError(`A tier for ${markVal} marks already exists.`);
      return;
    }
    setMarksDistribution((prev) => [...prev, { marks: markVal, count: 1 }].sort((a, b) => a.marks - b.marks));
    setCustomMarkInput("");
    setGenerationError(null);
  };

  // Remove mark category
  const handleRemoveTier = (markValue) => {
    if (marksDistribution.length <= 1) {
      setGenerationError("At least one marks category is required.");
      return;
    }
    setMarksDistribution((prev) => prev.filter((item) => item.marks !== markValue));
  };

  // Reset to default distribution
  const handleAutoFitDistribution = () => {
    const half = Math.floor(totalQuestions / 2);
    const rest = totalQuestions - half;
    setMarksDistribution([
      { marks: 5, count: half },
      { marks: 10, count: rest },
    ]);
  };

  // Generate Assignment
  const handleGenerate = async () => {
    setGenerationError(null);
    setStatusMessage(null);

    // Validation
    if (!uploadedFile && !notesText.trim()) {
      setGenerationError("Please provide course notes either by uploading a document or pasting text.");
      return;
    }

    if (!isDistributionValid) {
      setGenerationError(
        `Distribution mismatch: You configured ${sumConfiguredQuestions} questions, but total question count is set to ${totalQuestions}. Adjust counts to match.`
      );
      return;
    }

    setIsGenerating(true);

    try {
      const email = sessionStorage.getItem("userEmail") || localStorage.getItem("userEmail") || "";
      const payload = {
        title: title.trim(),
        subject: subject.trim() || "Course Theory Assignment",
        semester,
        instructions,
        notesText: notesText.trim(),
        totalQuestions: Number(totalQuestions),
        marksDistribution: marksDistribution.filter((item) => item.count > 0),
        createdBy: email,
      };

      const result = await generateAssignment(payload, uploadedFile);

      if (result.success && result.questions && result.questions.length > 0) {
        setCurrentAssignment({
          paperId: result.paperId,
          title: result.title || title || "Theory Assignment",
          subject: result.subject || subject || "Academic Course",
          semester,
          instructions: result.instructions || instructions,
          totalQuestions: result.totalQuestions || result.questions.length,
          totalMarks: result.totalMarks,
          marksDistribution: result.marksDistribution || marksDistribution,
          questions: result.questions,
          publicationStatus: "DRAFT",
        });
        setViewMode("REVIEW");
        setStatusMessage("Theory assignment successfully generated from syllabus notes!");
      } else {
        setGenerationError(result.error || "Failed to generate assignment questions from the provided notes.");
      }
    } catch (err) {
      setGenerationError(err.response?.data?.error || err.message || "Network error while generating assignment.");
    } finally {
      setIsGenerating(false);
    }
  };

  // Regenerate single question
  const handleRegenerateSingle = async (index) => {
    if (!currentAssignment || !currentAssignment.questions[index]) return;
    const targetQ = currentAssignment.questions[index];
    setRegeneratingIndex(index);
    setGenerationError(null);

    try {
      const existing = currentAssignment.questions.map((q) => q.text);
      const res = await regenerateTheoryQuestion({
        questionId: targetQ.questionId,
        questionNumber: targetQ.questionNumber,
        marks: targetQ.marks,
        subject: currentAssignment.subject,
        topic: targetQ.topic,
        notesText,
        existingQuestions: existing,
      });

      if (res.success && res.question) {
        const updated = [...currentAssignment.questions];
        updated[index] = { ...updated[index], ...res.question };
        setCurrentAssignment({ ...currentAssignment, questions: updated });
        setStatusMessage(`Question ${index + 1} regenerated with fresh syllabus concept.`);
      }
    } catch (err) {
      setGenerationError(err.response?.data?.error || "Could not regenerate question.");
    } finally {
      setRegeneratingIndex(null);
    }
  };

  // Question editing handlers
  const handleQuestionTextChange = (index, newText) => {
    const updated = [...currentAssignment.questions];
    updated[index].text = newText;
    setCurrentAssignment({ ...currentAssignment, questions: updated });
  };

  const handleQuestionMarksChange = (index, newMarks) => {
    const val = parseFloat(newMarks) || 0;
    const updated = [...currentAssignment.questions];
    updated[index].marks = val;
    const newTotal = updated.reduce((acc, q) => acc + (q.marks || 0), 0);
    setCurrentAssignment({ ...currentAssignment, questions: updated, totalMarks: newTotal });
  };

  const handleDeleteQuestion = (index) => {
    if (currentAssignment.questions.length <= 1) {
      setGenerationError("An assignment must have at least one question.");
      return;
    }
    const updated = currentAssignment.questions
      .filter((_, idx) => idx !== index)
      .map((q, idx) => ({ ...q, questionNumber: idx + 1, questionId: `Q${idx + 1}` }));
    const newTotal = updated.reduce((acc, q) => acc + (q.marks || 0), 0);
    setCurrentAssignment({
      ...currentAssignment,
      questions: updated,
      totalQuestions: updated.length,
      totalMarks: newTotal,
    });
  };

  const handleAddBlankQuestion = () => {
    const nextNum = currentAssignment.questions.length + 1;
    const newQ = {
      questionId: `Q${nextNum}`,
      questionNumber: nextNum,
      text: "Explain the theoretical architecture and working principles of the module topic.",
      marks: 10.0,
      topic: "Core Syllabus Concept",
      expectedAnswerDepth: "Detailed analytical explanation (~2 pages).",
    };
    const updated = [...currentAssignment.questions, newQ];
    const newTotal = updated.reduce((acc, q) => acc + (q.marks || 0), 0);
    setCurrentAssignment({
      ...currentAssignment,
      questions: updated,
      totalQuestions: updated.length,
      totalMarks: newTotal,
    });
  };

  // Save Draft
  const handleSaveDraft = async () => {
    if (!currentAssignment) return;
    setStatusMessage(null);
    setGenerationError(null);

    try {
      const email = sessionStorage.getItem("userEmail") || localStorage.getItem("userEmail") || "";
      const res = await saveAssignmentDraft(
        {
          paperId: currentAssignment.paperId,
          title: currentAssignment.title,
          subject: currentAssignment.subject,
          semester: currentAssignment.semester,
          totalMarks: currentAssignment.totalMarks,
          instructions: currentAssignment.instructions,
          questions: currentAssignment.questions,
        },
        email
      );

      if (res.success) {
        setStatusMessage("Assignment draft saved successfully in your faculty repository.");
        loadTeacherHistory();
      }
    } catch (err) {
      setGenerationError(err.response?.data?.error || "Failed to save assignment draft.");
    }
  };

  // Publish to Students
  const handlePublish = async () => {
    if (!currentAssignment) return;
    setStatusMessage(null);
    setGenerationError(null);

    try {
      const email = sessionStorage.getItem("userEmail") || localStorage.getItem("userEmail") || "";
      // Save draft first to persist latest edits
      await saveAssignmentDraft(
        {
          paperId: currentAssignment.paperId,
          title: currentAssignment.title,
          subject: currentAssignment.subject,
          semester: currentAssignment.semester,
          totalMarks: currentAssignment.totalMarks,
          instructions: currentAssignment.instructions,
          questions: currentAssignment.questions,
        },
        email
      );

      const pubRes = await publishAssignment(currentAssignment.paperId, email);
      if (pubRes.success) {
        setCurrentAssignment({ ...currentAssignment, publicationStatus: "PUBLISHED" });
        setStatusMessage("Assignment published successfully! It is now accessible on the Student Portal.");
        loadTeacherHistory();
      }
    } catch (err) {
      setGenerationError(err.response?.data?.error || "Failed to publish assignment.");
    }
  };

  // Download PDF
  const handleDownloadPdf = () => {
    if (!currentAssignment) return;
    try {
      const file = downloadAssignmentPdf(currentAssignment);
      setStatusMessage(`Downloaded ${file} successfully.`);
    } catch (err) {
      setGenerationError("Failed to generate PDF document: " + err.message);
    }
  };

  return (
    <div className="assignment-gen-page">
      <Navbar />

      <div className="assignment-gen-shell">
        {/* TOP BAR / NAVIGATION */}
        <div className="assignment-top-bar">
          <div className="top-bar-left">
            <button
              type="button"
              className="back-btn"
              onClick={() => navigate("/teacher/dashboard")}
            >
              <ArrowLeft size={16} />
              <span>Back to Dashboard</span>
            </button>
            <div className="title-cluster">
              <h1>AI Theory Assignment Generator</h1>
              <span className="badge-tag">Syllabus Grounded</span>
            </div>
          </div>

          <div className="top-bar-right">
            <button
              type="button"
              className={`mode-toggle-btn ${viewMode === "CREATE" ? "active" : ""}`}
              onClick={() => setViewMode("CREATE")}
            >
              <Edit3 size={15} />
              <span>Assignment Studio</span>
            </button>
            {currentAssignment && (
              <button
                type="button"
                className={`mode-toggle-btn ${viewMode === "REVIEW" ? "active" : ""}`}
                onClick={() => setViewMode("REVIEW")}
              >
                <Eye size={15} />
                <span>Review &amp; Edit ({currentAssignment.questions?.length || 0})</span>
              </button>
            )}
            <button
              type="button"
              className={`mode-toggle-btn ${viewMode === "HISTORY" ? "active" : ""}`}
              onClick={() => {
                setViewMode("HISTORY");
                loadTeacherHistory();
              }}
            >
              <BookOpen size={15} />
              <span>My Assignments ({savedAssignments.length})</span>
            </button>
          </div>
        </div>

        {/* FEEDBACK BANNERS */}
        {generationError && (
          <div className="feedback-banner error animate-fade-in">
            <AlertCircle size={18} />
            <div className="feedback-text">{generationError}</div>
            <button
              type="button"
              className="banner-dismiss"
              onClick={() => setGenerationError(null)}
            >
              ✕
            </button>
          </div>
        )}

        {statusMessage && (
          <div className="feedback-banner success animate-fade-in">
            <CheckCircle2 size={18} />
            <div className="feedback-text">{statusMessage}</div>
            <button
              type="button"
              className="banner-dismiss"
              onClick={() => setStatusMessage(null)}
            >
              ✕
            </button>
          </div>
        )}

        {/* VIEW 1: CREATION / CONFIGURATION STUDIO */}
        {viewMode === "CREATE" && (
          <div className="assignment-creation-layout animate-fade-in">
            {/* LEFT COLUMN: Metadata & Notes Upload */}
            <div className="creation-left-col">
              {/* Card 1: Assignment Details */}
              <div className="studio-card">
                <div className="studio-card-head">
                  <div className="card-step-badge">1</div>
                  <div>
                    <h3>Assignment Details</h3>
                    <p>Specify course credentials and general examination instructions.</p>
                  </div>
                </div>

                <div className="form-group-grid">
                  <div className="form-field">
                    <label>Assignment Title (Optional)</label>
                    <input
                      type="text"
                      className="studio-input"
                      placeholder="e.g. Distributed Systems &amp; Consensus Assignment"
                      value={title}
                      onChange={(e) => setTitle(e.target.value)}
                    />
                    <span className="field-hint">Auto-suggested from syllabus notes if left blank</span>
                  </div>

                  <div className="form-field">
                    <label>Course / Subject Name *</label>
                    <input
                      type="text"
                      className="studio-input"
                      placeholder="e.g. Cloud Computing &amp; Virtualization"
                      value={subject}
                      onChange={(e) => setSubject(e.target.value)}
                    />
                  </div>

                  <div className="form-row-two">
                    <div className="form-field">
                      <label>Academic Semester</label>
                      <select
                        className="studio-select"
                        value={semester}
                        onChange={(e) => setSemester(e.target.value)}
                      >
                        <option value="1st Sem">1st Semester</option>
                        <option value="2nd Sem">2nd Semester</option>
                        <option value="3rd Sem">3rd Semester</option>
                        <option value="4th Sem">4th Semester</option>
                        <option value="5th Sem">5th Semester</option>
                        <option value="6th Sem">6th Semester</option>
                        <option value="7th Sem">7th Semester</option>
                        <option value="8th Sem">8th Semester</option>
                      </select>
                    </div>

                    <div className="form-field">
                      <label>Total Questions Required</label>
                      <input
                        type="number"
                        min="1"
                        max="50"
                        className="studio-input"
                        value={totalQuestions}
                        onChange={(e) => setTotalQuestions(Math.max(1, parseInt(e.target.value, 10) || 1))}
                      />
                    </div>
                  </div>

                  <div className="form-field">
                    <label>Instructions for Students</label>
                    <textarea
                      rows={2}
                      className="studio-textarea"
                      value={instructions}
                      onChange={(e) => setInstructions(e.target.value)}
                    />
                  </div>
                </div>
              </div>

              {/* Card 2: Academic Notes Source */}
              <div className="studio-card">
                <div className="studio-card-head">
                  <div className="card-step-badge">2</div>
                  <div>
                    <h3>Academic Notes Source</h3>
                    <p>Upload lecture notes (PDF, DOCX, TXT) or paste curriculum content.</p>
                  </div>
                </div>

                <div className="source-tabs">
                  <button
                    type="button"
                    className={`source-tab-btn ${sourceType === "file" ? "active" : ""}`}
                    onClick={() => setSourceType("file")}
                  >
                    <Upload size={14} />
                    <span>Upload Notes Document</span>
                  </button>
                  <button
                    type="button"
                    className={`source-tab-btn ${sourceType === "text" ? "active" : ""}`}
                    onClick={() => setSourceType("text")}
                  >
                    <FileText size={14} />
                    <span>Paste Notes Text</span>
                  </button>
                </div>

                {sourceType === "file" && (
                  <div className="dropzone-wrapper">
                    {!uploadedFile ? (
                      <div
                        className="file-dropzone"
                        onClick={() => fileInputRef.current?.click()}
                      >
                        <Upload size={32} className="dropzone-icon" />
                        <div className="dropzone-title">Click to upload lecture notes</div>
                        <div className="dropzone-sub">Supports PDF, DOCX, and TXT files up to 15MB</div>
                        <input
                          ref={fileInputRef}
                          type="file"
                          accept=".pdf,.docx,.txt"
                          style={{ display: "none" }}
                          onChange={handleFileChange}
                        />
                      </div>
                    ) : (
                      <div className="uploaded-file-banner">
                        <div className="file-info-group">
                          <FileCheck size={24} className="file-icon-check" />
                          <div>
                            <div className="uploaded-filename">{uploadedFile.name}</div>
                            <div className="uploaded-meta">
                              {(uploadedFile.size / 1024).toFixed(1)} KB •{" "}
                              {isExtractingFile
                                ? "Extracting text..."
                                : `${extractedCharCount.toLocaleString()} characters extracted`}
                            </div>
                          </div>
                        </div>
                        <button
                          type="button"
                          className="file-remove-btn"
                          onClick={handleRemoveFile}
                        >
                          Remove
                        </button>
                      </div>
                    )}
                  </div>
                )}

                {sourceType === "text" && (
                  <div className="textarea-wrapper">
                    <textarea
                      className="notes-pasted-textarea"
                      rows={9}
                      placeholder="Paste your lecture notes, module descriptions, key concepts, formulas, and syllabus topics here..."
                      value={notesText}
                      onChange={(e) => {
                        setNotesText(e.target.value);
                        setExtractedCharCount(e.target.value.length);
                      }}
                    />
                    <div className="textarea-meta-bar">
                      <span>{notesText.length.toLocaleString()} characters entered</span>
                      {notesText.length > 0 && notesText.length < 30 && (
                        <span className="text-warning">Minimum 30 characters needed</span>
                      )}
                    </div>
                  </div>
                )}
              </div>
            </div>

            {/* RIGHT COLUMN: Marks Distribution Builder & Summary */}
            <div className="creation-right-col">
              <div className="studio-card sticky-card">
                <div className="studio-card-head">
                  <div className="card-step-badge accent">3</div>
                  <div>
                    <h3>Flexible Marks Distribution</h3>
                    <p>Assign question counts per mark value (e.g. 5M, 10M, 15M, Custom).</p>
                  </div>
                </div>

                {/* Validation Status Indicator */}
                <div
                  className={`distribution-status-box ${isDistributionValid ? "valid" : "warning"}`}
                >
                  <div className="status-metric-row">
                    <div>
                      <span className="status-label">Questions Configured:</span>
                      <strong className="status-value">
                        {sumConfiguredQuestions} / {totalQuestions}
                      </strong>
                    </div>
                    <div>
                      <span className="status-label">Total Marks:</span>
                      <strong className="status-value highlight">{totalAssignmentMarks} Marks</strong>
                    </div>
                  </div>

                  {!isDistributionValid && (
                    <div className="status-warning-text">
                      Sum of questions ({sumConfiguredQuestions}) must match total ({totalQuestions}).{" "}
                      <button
                        type="button"
                        className="link-autofit"
                        onClick={handleAutoFitDistribution}
                      >
                        Auto-balance
                      </button>
                    </div>
                  )}
                </div>

                {/* Tiers List */}
                <div className="tiers-list">
                  {marksDistribution.map((tier) => (
                    <div key={tier.marks} className="tier-row-card">
                      <div className="tier-mark-badge">{tier.marks} Marks</div>
                      <div className="tier-controls">
                        <label className="tier-count-label">Questions:</label>
                        <input
                          type="number"
                          min="0"
                          max={totalQuestions}
                          className="tier-count-input"
                          value={tier.count}
                          onChange={(e) => handleUpdateTierCount(tier.marks, e.target.value)}
                        />
                        <span className="tier-subtotal">
                          = {(tier.marks * tier.count)}M
                        </span>
                        <button
                          type="button"
                          className="tier-delete-btn"
                          title="Remove mark tier"
                          onClick={() => handleRemoveTier(tier.marks)}
                        >
                          ✕
                        </button>
                      </div>
                    </div>
                  ))}
                </div>

                {/* Add Custom Marks Tier */}
                <div className="add-custom-tier-box">
                  <label>Add Custom Marks Value:</label>
                  <div className="custom-tier-input-group">
                    <input
                      type="number"
                      min="1"
                      max="100"
                      placeholder="e.g. 8, 12, 20"
                      className="custom-tier-input"
                      value={customMarkInput}
                      onChange={(e) => setCustomMarkInput(e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === "Enter") handleAddCustomTier();
                      }}
                    />
                    <button
                      type="button"
                      className="btn-add-tier"
                      onClick={handleAddCustomTier}
                    >
                      <Plus size={14} />
                      <span>Add Tier</span>
                    </button>
                  </div>
                </div>

                {/* Generation Action Button */}
                <div className="generate-action-section">
                  <button
                    type="button"
                    className="btn-primary-generate"
                    disabled={isGenerating || !isDistributionValid}
                    onClick={handleGenerate}
                  >
                    {isGenerating ? (
                      <>
                        <RefreshCw size={18} className="spinner-icon" />
                        <span>Synthesizing Grounded Questions...</span>
                      </>
                    ) : (
                      <>
                        <Sparkles size={18} />
                        <span>Generate Assignment ({totalQuestions} Qs • {totalAssignmentMarks}M)</span>
                      </>
                    )}
                  </button>

                  <p className="generation-disclaimer">
                    Grounds questions strictly in supplied notes. Calibrates complexity, diagrams, and answer depth to marks.
                  </p>
                </div>
              </div>
            </div>
          </div>
        )}

        {/* VIEW 2: REVIEW & EDITING STUDIO */}
        {viewMode === "REVIEW" && currentAssignment && (
          <div className="assignment-review-layout animate-fade-in">
            {/* SUMMARY ACTION BAR */}
            <div className="review-summary-bar">
              <div className="summary-info">
                <h2>{currentAssignment.title}</h2>
                <div className="summary-meta-row">
                  <span>Subject: <strong>{currentAssignment.subject}</strong></span>
                  <span>•</span>
                  <span>Paper ID: <strong>{currentAssignment.paperId}</strong></span>
                  <span>•</span>
                  <span>Questions: <strong>{currentAssignment.questions?.length}</strong></span>
                  <span>•</span>
                  <span>Max Marks: <strong>{currentAssignment.totalMarks} Marks</strong></span>
                  <span>•</span>
                  <span className={`status-pill ${currentAssignment.publicationStatus === "PUBLISHED" ? "pub" : "draft"}`}>
                    {currentAssignment.publicationStatus || "DRAFT"}
                  </span>
                </div>
              </div>

              <div className="summary-actions">
                <button
                  type="button"
                  className="action-btn secondary"
                  onClick={handleSaveDraft}
                >
                  <FileText size={15} />
                  <span>Save Draft</span>
                </button>

                <button
                  type="button"
                  className="action-btn primary"
                  onClick={handlePublish}
                >
                  <Send size={15} />
                  <span>Publish to Students</span>
                </button>

                <button
                  type="button"
                  className="action-btn download"
                  onClick={handleDownloadPdf}
                >
                  <Download size={15} />
                  <span>Download Assignment PDF</span>
                </button>
              </div>
            </div>

            {/* QUESTIONS LIST */}
            <div className="review-questions-container">
              <div className="questions-section-head">
                <h3>Theory Questions ({currentAssignment.questions?.length})</h3>
                <button
                  type="button"
                  className="btn-add-question-blank"
                  onClick={handleAddBlankQuestion}
                >
                  <Plus size={14} />
                  <span>Add Question</span>
                </button>
              </div>

              <div className="questions-card-stack">
                {currentAssignment.questions?.map((question, idx) => (
                  <div key={question.questionId || idx} className="question-review-card">
                    <div className="question-card-top">
                      <div className="q-badge-row">
                        <span className="q-num-pill">
                          {question.questionId || `Q${idx + 1}`}
                        </span>
                        <span className="q-topic-tag">
                          {question.topic || "Core Syllabus"}
                        </span>
                      </div>

                      <div className="q-actions-row">
                        <div className="q-marks-editor">
                          <label>Marks:</label>
                          <input
                            type="number"
                            min="1"
                            max="50"
                            className="q-marks-input"
                            value={question.marks}
                            onChange={(e) => handleQuestionMarksChange(idx, e.target.value)}
                          />
                        </div>

                        <button
                          type="button"
                          className="q-action-btn regen"
                          title="Regenerate this specific question"
                          disabled={regeneratingIndex === idx}
                          onClick={() => handleRegenerateSingle(idx)}
                        >
                          <RefreshCw
                            size={14}
                            className={regeneratingIndex === idx ? "spinner-icon" : ""}
                          />
                          <span>{regeneratingIndex === idx ? "Regenerating..." : "Regenerate"}</span>
                        </button>

                        <button
                          type="button"
                          className="q-action-btn delete"
                          title="Remove question"
                          onClick={() => handleDeleteQuestion(idx)}
                        >
                          <Trash2 size={14} />
                        </button>
                      </div>
                    </div>

                    <div className="question-text-editor-box">
                      <textarea
                        rows={3}
                        className="question-edit-textarea"
                        value={question.text}
                        onChange={(e) => handleQuestionTextChange(idx, e.target.value)}
                      />
                    </div>

                    {question.expectedAnswerDepth && (
                      <div className="q-depth-hint">
                        <strong>Expected Depth:</strong> {question.expectedAnswerDepth}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            </div>
          </div>
        )}

        {/* VIEW 3: SAVED ASSIGNMENTS HISTORY */}
        {viewMode === "HISTORY" && (
          <div className="assignment-history-layout animate-fade-in">
            <div className="history-header">
              <h2>My Created Theory Assignments</h2>
              <p>Manage drafts, publish to student classrooms, or download PDF documents.</p>
            </div>

            {isLoadingHistory ? (
              <div className="history-loading">
                <RefreshCw size={24} className="spinner-icon" />
                <span>Loading your saved assignments...</span>
              </div>
            ) : savedAssignments.length === 0 ? (
              <div className="history-empty-state">
                <BookOpen size={48} className="empty-icon" />
                <h3>No Assignments Created Yet</h3>
                <p>Generate theory assignments from lecture notes and save or publish them here.</p>
                <button
                  type="button"
                  className="btn-create-first"
                  onClick={() => setViewMode("CREATE")}
                >
                  Create Your First Assignment
                </button>
              </div>
            ) : (
              <div className="history-grid">
                {savedAssignments.map((assign) => (
                  <div key={assign.paperId} className="history-card">
                    <div className="history-card-top">
                      <span className={`status-pill ${assign.publicationStatus === "PUBLISHED" ? "pub" : "draft"}`}>
                        {assign.publicationStatus || "DRAFT"}
                      </span>
                      <span className="history-date">
                        {assign.uploadedAt ? new Date(assign.uploadedAt).toLocaleDateString() : "Recent"}
                      </span>
                    </div>

                    <h3 className="history-title">{assign.examName || assign.subject || "Theory Assignment"}</h3>
                    <div className="history-subject">{assign.subject}</div>

                    <div className="history-metrics">
                      <span>• {assign.questions?.length || 0} Questions</span>
                      <span>• {assign.totalMarks || 0} Total Marks</span>
                      <span>• {assign.semester || "5th Sem"}</span>
                    </div>

                    <div className="history-actions">
                      <button
                        type="button"
                        className="btn-history-view"
                        onClick={() => {
                          setCurrentAssignment({
                            paperId: assign.paperId,
                            title: assign.examName || assign.subject,
                            subject: assign.subject,
                            semester: assign.semester,
                            instructions: assign.duration || "",
                            totalQuestions: assign.questions?.length || 0,
                            totalMarks: assign.totalMarks || 0,
                            publicationStatus: assign.publicationStatus,
                            questions: (assign.questions || []).map((q, idx) => ({
                              questionId: q.questionId || `Q${idx + 1}`,
                              questionNumber: idx + 1,
                              text: q.text,
                              marks: q.marks || 5.0,
                              topic: q.topic || "Core",
                              expectedAnswerDepth: q.explanation || "",
                            })),
                          });
                          setViewMode("REVIEW");
                        }}
                      >
                        <Eye size={14} />
                        <span>Open &amp; Edit</span>
                      </button>

                      <button
                        type="button"
                        className="btn-history-download"
                        onClick={() => {
                          const formatted = {
                            paperId: assign.paperId,
                            title: assign.examName || assign.subject,
                            subject: assign.subject,
                            totalMarks: assign.totalMarks,
                            totalQuestions: assign.questions?.length,
                            questions: assign.questions || [],
                          };
                          downloadAssignmentPdf(formatted);
                        }}
                      >
                        <Download size={14} />
                        <span>PDF</span>
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
