import { useState, useEffect } from "react";
import { useNavigate } from "react-router-dom";
import toast from "react-hot-toast";
import Navbar from "../../components/Navbar";
import {
  getAllPapers,
  previewPaper,
  uploadPaper,
  deletePaper,
  updatePaper,
  togglePaperPractice,
} from "../../services/paperService";
import "./ManagePapers.css";

function ManagePapers() {
  const navigate = useNavigate();

  // Papers and Library State
  const [papers, setPapers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [searchQuery, setSearchQuery] = useState("");
  const [categoryFilter, setCategoryFilter] = useState("ALL"); // ALL, IA-1, IA-2, IA-3, SEMESTER

  // Two-Pane View Toggle (Left Upload Pane)
  const [showUploadPane, setShowUploadPane] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [dragOver, setDragOver] = useState(false);

  // Upload Form State (all populated dynamically from extracted paper; no hardcoded defaults)
  const [file, setFile] = useState(null);
  const [extractingPreview, setExtractingPreview] = useState(false);
  const [subject, setSubject] = useState("");
  const [courseCode, setCourseCode] = useState("");
  const [examCategory, setExamCategory] = useState(""); // "", "IA-1", "IA-2", "IA-3", "SEM_EXAM"
  const [examNameOverride, setExamNameOverride] = useState("");
  const [semester, setSemester] = useState("");
  const [extractedMaxMarks, setExtractedMaxMarks] = useState(null);
  const [editedMaxMarks, setEditedMaxMarks] = useState("");

  // Ingestion Extraction Result & Validation Modal/Drawer
  const [activeBlueprintPaper, setActiveBlueprintPaper] = useState(null);
  const [expandedQuestions, setExpandedQuestions] = useState({});
  const [blueprintEditing, setBlueprintEditing] = useState(false);
  const [editedQuestions, setEditedQuestions] = useState([]);
  const [savingBlueprint, setSavingBlueprint] = useState(false);

  // Practice Toggle updating tracker
  const [updatingPracticeId, setUpdatingPracticeId] = useState(null);

  // Load Papers on Mount
  useEffect(() => {
    fetchPapers();
  }, []);

  const fetchPapers = async () => {
    try {
      setLoading(true);
      const data = await getAllPapers();
      setPapers(Array.isArray(data) ? data : []);
    } catch (err) {
      console.error(err);
      toast.error("Failed to load question paper library");
    } finally {
      setLoading(false);
    }
  };

  // Helper: map extracted examName / internalNo to dropdown value generically
  const mapExamToCategory = (examName, internalNo) => {
    const low = (examName || "").toLowerCase();
    if (internalNo === 3 || /\bia\s*[-–]?\s*(?:iii|3)\b|test\s*[-–]?\s*(?:iii|3)\b/.test(low)) return "IA-3";
    if (internalNo === 2 || /\bia\s*[-–]?\s*(?:ii|2)\b|test\s*[-–]?\s*(?:ii|2)\b/.test(low)) return "IA-2";
    if (internalNo === 1 || /\bia\s*[-–]?\s*(?:i|1)\b|test\s*[-–]?\s*(?:i|1)\b/.test(low)) return "IA-1";
    if (internalNo === 4 || /semester\s*end|\bsee\b|end\s*semester|final/.test(low)) return "SEM_EXAM";
    return "";
  };

  // Helper: compute effective max marks dynamically from questions if header maxMarks is missing
  const computeEffectiveMaxMarks = (questions = []) => {
    if (!Array.isArray(questions) || questions.length === 0) return null;
    let total = 0;
    const grouped = {};
    questions.forEach((q) => {
      const m = Number(q.marks) || 0;
      const grp = (q.groupName || "").trim();
      if (!grp) {
        total += m;
      } else {
        const parent = (q.parentQuestion || q.questionId || "").trim();
        if (!grouped[grp]) grouped[grp] = {};
        grouped[grp][parent] = (grouped[grp][parent] || 0) + m;
      }
    });
    Object.values(grouped).forEach((parentTotals) => {
      const vals = Object.values(parentTotals);
      if (vals.length > 0) total += Math.max(...vals);
    });
    return total > 0 ? Math.round(total * 100) / 100 : null;
  };

  // Run dynamic metadata & blueprint preview extraction on file selection
  const runPreviewExtraction = async (selectedFile) => {
    setFile(selectedFile);
    // Reset stale values from any previous file
    setSubject("");
    setCourseCode("");
    setSemester("");
    setExamCategory("");
    setExamNameOverride("");
    setExtractedMaxMarks(null);

    const previewData = new FormData();
    previewData.append("file", selectedFile);

    try {
      setExtractingPreview(true);
      const preview = await previewPaper(previewData);
      if (preview) {
        if (preview.subject) setSubject(preview.subject);
        if (preview.subjectCode) setCourseCode(preview.subjectCode);
        if (preview.semester) setSemester(String(preview.semester));
        if (preview.examName) setExamNameOverride(preview.examName);
        const mappedCat = mapExamToCategory(preview.examName, preview.internalNo);
        if (mappedCat) setExamCategory(mappedCat);
        const dynMarks =
          preview.maxMarks != null && Number(preview.maxMarks) > 0
            ? Number(preview.maxMarks)
            : computeEffectiveMaxMarks(preview.questions);
        if (dynMarks != null) setExtractedMaxMarks(dynMarks);

        const qLen = Array.isArray(preview.questions) ? preview.questions.length : 0;
        if (qLen > 0) {
          toast.success(`Extracted metadata & ${qLen} question${qLen === 1 ? "" : "s"}. Review before saving.`);
        } else {
          toast("Document loaded. Fill in any missing fields before uploading.", { icon: "ℹ️" });
        }
      }
    } catch (err) {
      console.error("Preview extraction error:", err);
      toast("Could not auto-extract preview metadata. You can enter details manually and upload.", { icon: "ℹ️" });
    } finally {
      setExtractingPreview(false);
    }
  };

  // Drag and Drop handlers
  const handleFileDrop = (e) => {
    e.preventDefault();
    setDragOver(false);
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      runPreviewExtraction(e.dataTransfer.files[0]);
    }
  };

  const handleFileChange = (e) => {
    if (e.target.files && e.target.files[0]) {
      runPreviewExtraction(e.target.files[0]);
    }
  };

  const formatFileSize = (bytes) => {
    if (!bytes) return "0 B";
    const k = 1024;
    const sizes = ["B", "KB", "MB", "GB"];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + " " + sizes[i];
  };

  // Upload Submission Handler
  const handleUploadSubmit = async (e) => {
    e.preventDefault();
    if (!file) {
      toast.error("Please select a question paper file (PDF/DOCX) to upload");
      return;
    }

    try {
      setUploading(true);
      let internalNo = "";
      let examName = examNameOverride.trim();

      if (examCategory === "IA-1") {
        internalNo = "1";
        if (!examName) examName = "Internal Assessment Test-I";
      } else if (examCategory === "IA-2") {
        internalNo = "2";
        if (!examName) examName = "Internal Assessment Test-II";
      } else if (examCategory === "IA-3") {
        internalNo = "3";
        if (!examName) examName = "Internal Assessment Test-III";
      } else if (examCategory === "SEM_EXAM") {
        internalNo = "4";
        if (!examName) examName = "Semester End Examination";
      }

      const formData = new FormData();
      formData.append("file", file);
      if (courseCode.trim()) {
        formData.append("courseCode", courseCode.trim().toUpperCase());
        formData.append("paperId", `${courseCode.trim().toLowerCase()}-${Date.now().toString().slice(-6)}`);
      }
      if (subject.trim()) {
        formData.append("subject", subject.trim());
      }
      if (semester.trim()) {
        formData.append("semester", semester.trim());
      }
      if (internalNo) {
        formData.append("internalNo", internalNo);
      }
      if (examName) {
        formData.append("examName", examName);
      }

      const parsedPaper = await uploadPaper(formData);

      toast.success("Question Paper Uploaded & Synthesized Successfully!");

      // Open the blueprint validation modal immediately for review
      if (parsedPaper && parsedPaper.questions && parsedPaper.questions.length > 0) {
        openBlueprintModal(parsedPaper);
      }

      // Reset upload inputs
      setFile(null);
      setSubject("");
      setCourseCode("");
      setSemester("");
      setExamCategory("");
      setExamNameOverride("");
      setExtractedMaxMarks(null);
      setShowUploadPane(false);

      // Refresh paper list
      fetchPapers();
    } catch (err) {
      console.error(err);
      const msg =
        (typeof err.response?.data === "string" && err.response.data) ||
        err.response?.data?.message ||
        "Failed to upload and parse question paper";
      toast.error(msg);
    } finally {
      setUploading(false);
    }
  };

  // Delete Paper Handler
  const handleDeletePaper = async (paper, e) => {
    e.stopPropagation();
    const identifier = paper.id || paper.paperId;
    if (!window.confirm(`Are you sure you want to delete question paper "${paper.subject || identifier}"?`)) {
      return;
    }

    try {
      await deletePaper(identifier);
      toast.success("Question paper deleted successfully");
      setPapers((prev) => prev.filter((p) => (p.id || p.paperId) !== identifier));
      if (activeBlueprintPaper && (activeBlueprintPaper.id || activeBlueprintPaper.paperId) === identifier) {
        setActiveBlueprintPaper(null);
      }
    } catch (err) {
      console.error(err);
      const msg =
        (typeof err.response?.data === "string" && err.response.data) ||
        err.response?.data?.message ||
        "Failed to delete paper";
      toast.error(msg);
    }
  };

  // Practice Permission Switch Toggle
  const handleTogglePractice = async (paper, e) => {
    if (e) e.stopPropagation();
    const identifier = paper.paperId || paper.id;
    const currentStatus = paper.allowedForPractice === true || paper.paperCategory === "PRACTICE";
    const nextStatus = !currentStatus;
    const assignedSem = paper.assignedSemester || paper.semester || "6";

    try {
      setUpdatingPracticeId(identifier);
      await togglePaperPractice(identifier, nextStatus, assignedSem);

      setPapers((prev) =>
        prev.map((p) =>
          (p.paperId || p.id) === identifier
            ? { ...p, allowedForPractice: nextStatus, assignedSemester: assignedSem }
            : p
        )
      );

      if (activeBlueprintPaper && (activeBlueprintPaper.paperId || activeBlueprintPaper.id) === identifier) {
        setActiveBlueprintPaper((prev) => ({
          ...prev,
          allowedForPractice: nextStatus,
          assignedSemester: assignedSem,
        }));
      }

      if (nextStatus) {
        toast.success(`🎯 Practice enabled for "${paper.subject}" (Sem ${assignedSem})`);
      } else {
        toast.success(`Practice disabled for "${paper.subject}"`);
      }
    } catch (err) {
      console.error(err);
      toast.error("Failed to update practice permission");
    } finally {
      setUpdatingPracticeId(null);
    }
  };

  // Open Blueprint Modal & Prepare Questions State
  const openBlueprintModal = (paper) => {
    setActiveBlueprintPaper(paper);
    const qs = Array.isArray(paper.questions) ? paper.questions : [];
    // Deep clone questions for editing
    setEditedQuestions(JSON.parse(JSON.stringify(qs)));
    const dynMarks =
      paper.maxMarks != null && Number(paper.maxMarks) > 0
        ? Number(paper.maxMarks)
        : (paper.totalMarks != null && Number(paper.totalMarks) > 0
            ? Number(paper.totalMarks)
            : computeEffectiveMaxMarks(qs));
    setEditedMaxMarks(dynMarks != null ? String(dynMarks) : "");
    // Expand first 3 questions by default
    const expanded = {};
    qs.forEach((_, idx) => {
      if (idx < 3) expanded[idx] = true;
    });
    setExpandedQuestions(expanded);
    setBlueprintEditing(false);
  };

  const toggleQuestionAccordion = (idx) => {
    setExpandedQuestions((prev) => ({
      ...prev,
      [idx]: !prev[idx],
    }));
  };

  // Save Blueprint Changes
  const handleSaveBlueprint = async () => {
    if (!activeBlueprintPaper) return;
    const identifier = activeBlueprintPaper.paperId || activeBlueprintPaper.id;

    try {
      setSavingBlueprint(true);
      const parsedMaxMarks =
        editedMaxMarks !== "" && !isNaN(Number(editedMaxMarks)) && Number(editedMaxMarks) > 0
          ? Number(editedMaxMarks)
          : computeEffectiveMaxMarks(editedQuestions);
      const updatedData = {
        ...activeBlueprintPaper,
        maxMarks: parsedMaxMarks,
        totalMarks: parsedMaxMarks,
        questions: editedQuestions,
      };

      await updatePaper(identifier, updatedData);
      toast.success("Blueprint updated and saved successfully!");

      setActiveBlueprintPaper(updatedData);
      setBlueprintEditing(false);

      // Update in main list
      setPapers((prev) =>
        prev.map((p) => ((p.paperId || p.id) === identifier ? updatedData : p))
      );
    } catch (err) {
      console.error(err);
      toast.error("Failed to save blueprint changes");
    } finally {
      setSavingBlueprint(false);
    }
  };

  // Generic helper to determine Question Code, Section/Part, Choice Group, Marks & Topic (zero hardcoding)
  const getQuestionMeta = (q, idx) => {
    const rawId = (q.questionId || q.questionNumber || `Q${idx + 1}`).trim();
    const isMcq = q.questionType === "MCQ" || (Array.isArray(q.options) && q.options.length >= 2);

    if (isMcq) {
      const cleanCode = rawId.startsWith("Q") ? rawId : `Q${rawId}`;
      const part = q.section || (q.module ? `MODULE-${q.module}` : "—");
      const choiceGroup = q.correctOption ? `Ans: (${q.correctOption})` : (q.correctAnswer ? `Ans: (${q.correctAnswer})` : "MCQ");
      const marksVal = q.marks != null ? `${q.marks}M` : "—";
      const topicVal = q.topic || "—";
      return { cleanCode, part, choiceGroup, marksVal, topicVal, isMcq: true };
    }

    const cleanCode = rawId;
    const part = q.section || q.courseOutcome || "—";
    let choiceGroup = q.groupName || "";
    if (!choiceGroup && q.optionalWith) {
      choiceGroup = `${q.optionalWith} OR ${q.parentQuestion || cleanCode}`;
    }
    if (!choiceGroup) {
      choiceGroup = "Mandatory";
    }
    const marksVal = q.marks != null ? `${q.marks}M` : "—";
    const topicVal = q.topic || "—";

    return { cleanCode, part, choiceGroup, marksVal, topicVal, isMcq: false };
  };

  // Filtered Subject Paper Library
  const filteredPapers = papers.filter((paper) => {
    const s = searchQuery.toLowerCase();
    const pSubj = (paper.subject || "").toLowerCase();
    const pCode = (paper.subjectCode || "").toLowerCase();
    const pExam = (paper.examName || "").toLowerCase();

    const matchesSearch = !s || pSubj.includes(s) || pCode.includes(s) || pExam.includes(s);

    if (!matchesSearch) return false;

    if (categoryFilter === "ALL") return true;
    if (categoryFilter === "IA-1") return paper.internalNo === 1 || pExam.includes("i") || pExam.includes("1");
    if (categoryFilter === "IA-2") return paper.internalNo === 2 || pExam.includes("ii") || pExam.includes("2");
    if (categoryFilter === "IA-3") return paper.internalNo === 3 || pExam.includes("iii") || pExam.includes("3");
    if (categoryFilter === "SEMESTER") return paper.internalNo === 4 || pExam.includes("see") || pExam.includes("semester");

    return true;
  });

  return (
    <div className="manage-papers-studio-page">
      <Navbar />

      <div className="studio-container">
        {/* TOP COMMAND BAR */}
        <div className="studio-top-bar">
          <div className="top-bar-left">
            <button
              className="breadcrumb-back-btn"
              onClick={() => navigate("/teacher/dashboard")}
            >
              ← Back to Dashboard
            </button>
            <div className="title-with-badge">
              <h1>Question Papers &amp; Evaluation Studio</h1>
              <span className="studio-tag">VTU / Autonomous Standard</span>
            </div>
            <p className="studio-subtitle">
              Upload and extract question papers, configure IA blueprints, evaluate student answer submissions, and manage practice permissions.
            </p>
          </div>

          <div className="top-bar-actions">
            <button
              className="create-paper-action-btn"
              onClick={() => navigate("/teacher/papers/create")}
            >
              ✍️ Create Question Paper
            </button>
            <button
              className={`upload-toggle-btn ${showUploadPane ? "active" : ""}`}
              onClick={() => setShowUploadPane((prev) => !prev)}
            >
              {showUploadPane ? "✕ Close Upload Pane" : "+ Upload New Paper"}
            </button>
          </div>
        </div>

        {/* TWO-PANE COMMAND LAYOUT */}
        <div className={`studio-layout-grid ${showUploadPane ? "two-pane-open" : "single-pane"}`}>
          {/* LEFT PANE: COLLAPSIBLE UPLOAD CARD */}
          {showUploadPane && (
            <aside className="studio-left-pane">
              <div className="upload-command-card">
                <div className="pane-header">
                  <div className="pane-title-wrap">
                    <span className="pane-icon">📄</span>
                    <div>
                      <h3>Ingest Question Paper</h3>
                      <p>Upload PDF/DOCX to extract sub-questions &amp; topics</p>
                    </div>
                  </div>
                  <button
                    className="pane-close-btn"
                    onClick={() => setShowUploadPane(false)}
                    title="Close Upload Pane"
                  >
                    ×
                  </button>
                </div>

                <form onSubmit={handleUploadSubmit} className="upload-form">
                  {/* DRAG AND DROP ZONE */}
                  <div
                    className={`drop-zone ${dragOver ? "drag-active" : ""} ${file ? "has-file" : ""}`}
                    onDragOver={(e) => {
                      e.preventDefault();
                      setDragOver(true);
                    }}
                    onDragLeave={() => setDragOver(false)}
                    onDrop={handleFileDrop}
                  >
                    <input
                      type="file"
                      id="paperFileInput"
                      accept=".pdf,.docx,.doc,.txt,.png,.jpg,.jpeg,.webp"
                      onChange={handleFileChange}
                      style={{ display: "none" }}
                    />

                    {!file ? (
                      <label htmlFor="paperFileInput" className="drop-zone-label">
                        <div className="upload-cloud-icon">☁️</div>
                        <p className="drop-prompt">
                          Drag &amp; drop question paper PDF, or <span>Browse</span>
                        </p>
                        <span className="drop-formats">Supports VTU / Autonomous Exam formats</span>
                      </label>
                    ) : (
                      <div className="file-info-badge">
                        <div className="file-meta">
                          <span className="file-icon">📑</span>
                          <div className="file-text">
                            <strong>{file.name}</strong>
                            <span>{formatFileSize(file.size)}</span>
                          </div>
                        </div>
                        <button
                          type="button"
                          className="file-remove-btn"
                          onClick={() => {
                            setFile(null);
                            setSubject("");
                            setCourseCode("");
                            setSemester("");
                            setExamCategory("");
                            setExamNameOverride("");
                            setExtractedMaxMarks(null);
                          }}
                        >
                          ✕
                        </button>
                      </div>
                    )}
                  </div>

                  {extractingPreview && (
                    <div style={{ fontSize: "0.82rem", color: "#38bdf8", display: "flex", alignItems: "center", gap: 8 }}>
                      <span className="mini-spinner" /> Extracting paper metadata &amp; questions...
                    </div>
                  )}

                  {/* FORM INPUTS (Auto-populated from document, editable before saving) */}
                  <div className="form-group">
                    <label>Course / Subject Title *</label>
                    <input
                      type="text"
                      placeholder="Auto-detected from paper header"
                      value={subject}
                      onChange={(e) => setSubject(e.target.value)}
                      required
                    />
                  </div>

                  <div className="form-row-2">
                    <div className="form-group">
                      <label>Course Code</label>
                      <input
                        type="text"
                        placeholder="Auto-detected"
                        value={courseCode}
                        onChange={(e) => setCourseCode(e.target.value)}
                      />
                    </div>

                    <div className="form-group">
                      <label>Semester</label>
                      <select
                        value={semester}
                        onChange={(e) => setSemester(e.target.value)}
                      >
                        <option value="">Auto / Select</option>
                        <option value="1">1st Sem</option>
                        <option value="2">2nd Sem</option>
                        <option value="3">3rd Sem</option>
                        <option value="4">4th Sem</option>
                        <option value="5">5th Sem</option>
                        <option value="6">6th Sem</option>
                        <option value="7">7th Sem</option>
                        <option value="8">8th Sem</option>
                      </select>
                    </div>
                  </div>

                  <div className="form-group">
                    <label>Exam Category</label>
                    <select
                      value={examCategory}
                      onChange={(e) => {
                        setExamCategory(e.target.value);
                        setExamNameOverride("");
                      }}
                    >
                      <option value="">Auto / Select</option>
                      <option value="IA-1">Internal Assessment 1 (IA-1)</option>
                      <option value="IA-2">Internal Assessment 2 (IA-2)</option>
                      <option value="IA-3">Internal Assessment 3 (IA-3)</option>
                      <option value="SEM_EXAM">Semester End Exam (SEE)</option>
                    </select>
                  </div>

                  {extractedMaxMarks != null && (
                    <div style={{ fontSize: "0.82rem", color: "#34d399", background: "rgba(16, 185, 129, 0.1)", border: "1px solid rgba(16, 185, 129, 0.3)", borderRadius: 8, padding: "8px 12px" }}>
                      🎯 Detected Max Marks: <strong>{extractedMaxMarks}M</strong> (editable inside Edit Blueprint)
                    </div>
                  )}

                  <button
                    type="submit"
                    className="submit-ingest-btn"
                    disabled={uploading || extractingPreview || !file}
                  >
                    {uploading ? (
                      <span className="spinner-text">
                        <span className="mini-spinner" /> Synthesizing Paper Blueprint...
                      </span>
                    ) : (
                      "🚀 Upload & Synthesize Blueprint"
                    )}
                  </button>
                </form>
              </div>
            </aside>
          )}

          {/* RIGHT PANE: SUBJECT PAPER LIBRARY */}
          <main className="studio-right-pane">
            {/* SEARCH & FILTER CONTROLS */}
            <div className="library-toolbar">
              <div className="toolbar-search">
                <span className="search-icon">🔍</span>
                <input
                  type="text"
                  placeholder="Search by subject, course code (e.g. 21CS62) or exam..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                />
                {searchQuery && (
                  <button
                    className="clear-search-btn"
                    onClick={() => setSearchQuery("")}
                  >
                    ✕
                  </button>
                )}
              </div>

              <div className="category-pills">
                {[
                  { key: "ALL", label: "All Papers" },
                  { key: "IA-1", label: "IA-1" },
                  { key: "IA-2", label: "IA-2" },
                  { key: "IA-3", label: "IA-3" },
                  { key: "SEMESTER", label: "Semester SEE" },
                ].map((pill) => (
                  <button
                    key={pill.key}
                    className={`cat-pill ${categoryFilter === pill.key ? "active" : ""}`}
                    onClick={() => setCategoryFilter(pill.key)}
                  >
                    {pill.label}
                  </button>
                ))}
              </div>
            </div>

            {/* PAPERS GRID */}
            {loading ? (
              <div className="studio-loading-state">
                <div className="loading-orbit" />
                <p>Loading Question Paper Library...</p>
              </div>
            ) : filteredPapers.length === 0 ? (
              <div className="studio-empty-state">
                <div className="empty-icon">📑</div>
                <h3>No Question Papers Found</h3>
                <p>
                  {searchQuery
                    ? "No question papers matched your search query."
                    : "No question papers have been ingested yet. Click '+ Upload New Paper' to upload your first VTU/Autonomous exam paper."}
                </p>
                <button
                  className="empty-cta-btn"
                  onClick={() => setShowUploadPane(true)}
                >
                  + Upload Question Paper Now
                </button>
              </div>
            ) : (
              <div className="papers-studio-grid">
                {filteredPapers.map((paper) => {
                  const identifier = paper.paperId || paper.id;
                  const isPracticeEnabled =
                    paper.allowedForPractice === true || paper.paperCategory === "PRACTICE";
                  const qCount = paper.questions ? paper.questions.length : 0;
                  const intNo = Number(paper.internalNo) || null;
                  const semDisplay = paper.assignedSemester || paper.semester || "";
                  const cardMaxMarks =
                    paper.maxMarks != null && Number(paper.maxMarks) > 0
                      ? Number(paper.maxMarks)
                      : (paper.totalMarks != null && Number(paper.totalMarks) > 0
                          ? Number(paper.totalMarks)
                          : computeEffectiveMaxMarks(paper.questions));

                  let categoryBadge = paper.examName || "Assessment";
                  if (intNo === 1) categoryBadge = "IA-1";
                  else if (intNo === 2) categoryBadge = "IA-2";
                  else if (intNo === 3) categoryBadge = "IA-3";
                  else if (intNo === 4 || (paper.examName && paper.examName.toLowerCase().includes("see"))) {
                    categoryBadge = "Semester Exam";
                  }

                  return (
                    <div key={identifier} className="subject-paper-card">
                      {/* CARD TOP */}
                      <div className="card-header-row">
                        <div className="category-tag-badge">{categoryBadge}</div>
                        <button
                          className="card-delete-icon-btn"
                          title="Delete Paper"
                          onClick={(e) => handleDeletePaper(paper, e)}
                        >
                          🗑️
                        </button>
                      </div>

                      {/* SUBJECT TITLE */}
                      <h3 className="paper-subject-title">{paper.subject || "Untitled Examination Paper"}</h3>

                      {/* BADGES ROW */}
                      <div className="paper-badges-row">
                        {paper.subjectCode && (
                          <span className="meta-badge code-badge">
                            📌 {paper.subjectCode}
                          </span>
                        )}
                        {semDisplay && (
                          <span className="meta-badge sem-badge">
                            🎓 Sem {semDisplay}
                          </span>
                        )}
                        <span className="meta-badge count-badge">
                          📝 {qCount} Questions
                        </span>
                        {cardMaxMarks != null && (
                          <span className="meta-badge marks-badge">
                            🎯 {cardMaxMarks} Marks
                          </span>
                        )}
                      </div>

                      {/* PRACTICE PERMISSION SWITCH BAR */}
                      <div className="practice-permission-row">
                        <div className="practice-info">
                          <span className="practice-label">🎯 Student Practice &amp; Self-Test</span>
                          <span
                            className={`practice-status-chip ${isPracticeEnabled ? "enabled" : "disabled"}`}
                          >
                            {isPracticeEnabled ? `Active (Sem ${semDisplay})` : "Disabled"}
                          </span>
                        </div>

                        {/* TOGGLE SWITCH */}
                        <label className="toggle-switch-container">
                          <input
                            type="checkbox"
                            checked={isPracticeEnabled}
                            disabled={updatingPracticeId === identifier}
                            onChange={(e) => handleTogglePractice(paper, e)}
                          />
                          <span className="toggle-switch-slider" />
                        </label>
                      </div>

                      {/* ACTION BUTTONS */}
                      <div className="card-actions-grid">
                        <button
                          type="button"
                          className="action-btn blueprint-btn"
                          onClick={() => openBlueprintModal(paper)}
                        >
                          👁️ View &amp; Edit Blueprint
                        </button>

                        <button
                          type="button"
                          className="action-btn evaluate-btn"
                          onClick={() =>
                            navigate("/teacher/evaluate", {
                              state: {
                                paperId: paper.paperId,
                                subject: paper.subject,
                                semester: paper.semester || semDisplay,
                              },
                            })
                          }
                        >
                          ✍️ Evaluate Submissions
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </main>
        </div>
      </div>

      {/* ==================================================================== */}
      {/* BLUEPRINT & QUESTION VALIDATION MODAL / DRAWER                       */}
      {/* ==================================================================== */}
      {activeBlueprintPaper && (
        <div className="blueprint-modal-backdrop" onClick={() => setActiveBlueprintPaper(null)}>
          <div
            className="blueprint-modal-sheet"
            onClick={(e) => e.stopPropagation()}
          >
            {/* MODAL HEADER */}
            <div className="blueprint-modal-header">
              <div className="modal-title-wrap">
                <span className="blueprint-pill">EXAM BLUEPRINT SPECIFICATION</span>
                <h2>{activeBlueprintPaper.subject}</h2>
                <div className="blueprint-meta-chips">
                  <span>Course Code: <strong>{activeBlueprintPaper.subjectCode || "—"}</strong></span>
                  <span>Exam: <strong>{activeBlueprintPaper.examName || "—"}</strong></span>
                  <span>Semester: <strong>{activeBlueprintPaper.semester || "—"}</strong></span>
                  <span>Total Questions: <strong>{editedQuestions.length}</strong></span>
                  <span>
                    Max Marks:{" "}
                    {blueprintEditing ? (
                      <input
                        type="number"
                        className="inline-marks-input"
                        style={{ width: 68, display: "inline-block", marginLeft: 4 }}
                        value={editedMaxMarks}
                        onChange={(e) => setEditedMaxMarks(e.target.value)}
                      />
                    ) : (
                      <strong>
                        {activeBlueprintPaper.maxMarks != null
                          ? `${activeBlueprintPaper.maxMarks}M`
                          : (computeEffectiveMaxMarks(editedQuestions) != null
                              ? `${computeEffectiveMaxMarks(editedQuestions)}M`
                              : "—")}
                      </strong>
                    )}
                  </span>
                </div>
              </div>

              <div className="modal-top-actions">
                <button
                  className="open-editor-action-btn"
                  onClick={() =>
                    navigate("/teacher/papers/create", {
                      state: { parsedPaper: activeBlueprintPaper },
                    })
                  }
                  title="Open and edit full question paper / quiz in the rich editor"
                >
                  📝 Open in Paper / Quiz Editor →
                </button>
                {blueprintEditing ? (
                  <button
                    className="save-blueprint-btn"
                    onClick={handleSaveBlueprint}
                    disabled={savingBlueprint}
                  >
                    {savingBlueprint ? "Saving Changes..." : "💾 Save Blueprint"}
                  </button>
                ) : (
                  <button
                    className="edit-blueprint-btn"
                    onClick={() => setBlueprintEditing(true)}
                  >
                    ✏️ Edit Blueprint
                  </button>
                )}
                <button
                  className="close-modal-x"
                  onClick={() => setActiveBlueprintPaper(null)}
                >
                  ✕
                </button>
              </div>
            </div>

            {/* STRUCTURED BLUEPRINT TABLE / ACCORDION */}
            <div className="blueprint-modal-body">
              <div className="blueprint-table-header">
                <span className="col-code">Code</span>
                <span className="col-part">Part</span>
                <span className="col-choice">Choice Group</span>
                <span className="col-marks">Max Marks</span>
                <span className="col-topic">Synthesized Topic Name</span>
                <span className="col-actions">Actions</span>
              </div>

              {editedQuestions.length === 0 ? (
                <div className="no-questions-placeholder">
                  No questions found in this paper blueprint.
                </div>
              ) : (
                <div className="blueprint-questions-list">
                  {editedQuestions.map((q, idx) => {
                    const { cleanCode, part, choiceGroup, marksVal, topicVal } = getQuestionMeta(q, idx);
                    const isExpanded = expandedQuestions[idx];

                    return (
                      <div key={idx} className="blueprint-question-item">
                        {/* ACCORDION BAR */}
                        <div
                          className="question-summary-row"
                          onClick={() => toggleQuestionAccordion(idx)}
                        >
                          <span className="col-code">
                            <span className="code-tag">{cleanCode}</span>
                          </span>

                          <span className="col-part">
                            <span className="part-tag">{part}</span>
                          </span>

                          <span className="col-choice">
                            <span className="choice-tag">{choiceGroup}</span>
                          </span>

                          <span className="col-marks">
                            {blueprintEditing ? (
                              <input
                                type="number"
                                className="inline-marks-input"
                                value={q.marks || 10}
                                onClick={(e) => e.stopPropagation()}
                                onChange={(e) => {
                                  const val = Number(e.target.value);
                                  setEditedQuestions((prev) => {
                                    const next = [...prev];
                                    next[idx].marks = val;
                                    return next;
                                  });
                                }}
                              />
                            ) : (
                              <span className="marks-tag">{marksVal}</span>
                            )}
                          </span>

                          <span className="col-topic">
                            {blueprintEditing ? (
                              <input
                                type="text"
                                className="inline-topic-input"
                                value={q.topic || ""}
                                placeholder="Enter topic name..."
                                onClick={(e) => e.stopPropagation()}
                                onChange={(e) => {
                                  const val = e.target.value;
                                  setEditedQuestions((prev) => {
                                    const next = [...prev];
                                    next[idx].topic = val;
                                    return next;
                                  });
                                }}
                              />
                            ) : (
                              <span className="topic-text">{topicVal}</span>
                            )}
                          </span>

                          <span className="col-actions">
                            <button
                              type="button"
                              className="expand-arrow-btn"
                              title={isExpanded ? "Collapse Question Prompt" : "Expand Question Prompt"}
                            >
                              {isExpanded ? "▲" : "▼"}
                            </button>
                          </span>
                        </div>

                        {/* ACCORDION EXPANDED BODY (FULL QUESTION TEXT & MCQ OPTIONS) */}
                        {isExpanded && (
                          <div className="question-detail-expanded">
                            <div className="detail-meta-row">
                              <span className="label">Question Prompt:</span>
                              {q.bloomLevel && <span className="bloom-tag">Level: {q.bloomLevel}</span>}
                              {q.courseOutcome && <span className="co-tag">Outcome: {q.courseOutcome}</span>}
                              {(q.questionType === "MCQ" || (Array.isArray(q.options) && q.options.length >= 2)) && (
                                <span className="mcq-indicator-tag" style={{ background: "rgba(56, 189, 248, 0.15)", color: "#38bdf8", padding: "2px 8px", borderRadius: 4, fontWeight: 700 }}>
                                  🎯 Objective MCQ
                                </span>
                              )}
                            </div>

                            {blueprintEditing ? (
                              <textarea
                                className="prompt-editor-textarea"
                                rows={3}
                                value={q.text || q.prompt || ""}
                                onChange={(e) => {
                                  const val = e.target.value;
                                  setEditedQuestions((prev) => {
                                    const next = [...prev];
                                    next[idx].text = val;
                                    next[idx].prompt = val;
                                    return next;
                                  });
                                }}
                              />
                            ) : (
                              <p className="prompt-display-text">{q.text || q.prompt || "(No question text recorded)"}</p>
                            )}

                            {/* Render MCQ Options if question has options */}
                            {(q.questionType === "MCQ" || (Array.isArray(q.options) && q.options.length >= 2)) && (
                              <div className="blueprint-mcq-options-container" style={{ marginTop: 12 }}>
                                <div style={{ fontSize: "0.78rem", color: "#94a3b8", marginBottom: 6, fontWeight: 600 }}>
                                  MCQ Options:
                                </div>
                                <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", gap: 8 }}>
                                  {q.options.map((opt, optIdx) => {
                                    const optKey =
                                      typeof opt === "object" && opt !== null
                                        ? opt.key
                                        : (String(opt).match(/^[A-Da-d]/) ? String(opt)[0].toUpperCase() : String.fromCharCode(65 + optIdx));
                                    const optText =
                                      typeof opt === "object" && opt !== null
                                        ? opt.text
                                        : String(opt).replace(/^[A-Da-d][\)\.\:\s]+/, "").trim();
                                    const isCorrect = (q.correctOption || q.correctAnswer || "A").toUpperCase() === optKey;

                                    return (
                                      <div
                                        key={optIdx}
                                        style={{
                                          padding: "8px 12px",
                                          borderRadius: 8,
                                          background: isCorrect ? "rgba(16, 185, 129, 0.15)" : "rgba(255, 255, 255, 0.04)",
                                          border: `1px solid ${isCorrect ? "rgba(16, 185, 129, 0.4)" : "rgba(255, 255, 255, 0.08)"}`,
                                          display: "flex",
                                          alignItems: "center",
                                          gap: 8,
                                          fontSize: "0.82rem",
                                        }}
                                      >
                                        <span style={{ fontWeight: 700, color: isCorrect ? "#34d399" : "#c084fc" }}>
                                          {optKey})
                                        </span>
                                        <span style={{ color: isCorrect ? "#ecfdf5" : "#cbd5e1" }}>
                                          {optText}
                                        </span>
                                        {isCorrect && (
                                          <span style={{ marginLeft: "auto", fontSize: "0.7rem", color: "#34d399", fontWeight: 700 }}>
                                            ✓ Answer
                                          </span>
                                        )}
                                      </div>
                                    );
                                  })}
                                </div>
                                {q.explanation && (
                                  <div style={{ marginTop: 8, fontSize: "0.78rem", color: "#38bdf8" }}>
                                    💡 <em>Explanation:</em> {q.explanation}
                                  </div>
                                )}
                              </div>
                            )}
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>

            {/* MODAL FOOTER */}
            <div className="blueprint-modal-footer">
              <div className="footer-left">
                <span>
                  {(() => {
                    const displayMaxMarks =
                      editedMaxMarks !== "" && !isNaN(Number(editedMaxMarks)) && Number(editedMaxMarks) > 0
                        ? Number(editedMaxMarks)
                        : (activeBlueprintPaper.maxMarks != null
                            ? activeBlueprintPaper.maxMarks
                            : computeEffectiveMaxMarks(editedQuestions));
                    const choiceCount = new Set(
                      editedQuestions.map((q) => q.groupName).filter(Boolean)
                    ).size;
                    const groupSuffix = choiceCount > 0 ? ` • ${choiceCount} Choice Group${choiceCount === 1 ? "" : "s"}` : "";
                    return `${editedQuestions.length} Sub-Questions • ${displayMaxMarks != null ? `${displayMaxMarks}M` : "—"} Total${groupSuffix}`;
                  })()}
                </span>
              </div>
              <div className="footer-right">
                <button
                  type="button"
                  className="close-drawer-btn"
                  onClick={() => setActiveBlueprintPaper(null)}
                >
                  Close Specification
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

export default ManagePapers;