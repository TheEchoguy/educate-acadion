import React, { useState, useEffect } from "react";
import { useNavigate } from "react-router-dom";
import {
  FileText,
  Download,
  BookOpen,
  ArrowLeft,
  RefreshCw,
  Eye,
  CheckCircle2,
  Calendar,
  Layers,
  Award,
  AlertCircle,
  HelpCircle,
} from "lucide-react";
import Navbar from "../../components/Navbar";
import { getStudentAssignments } from "../../services/assignmentService";
import { downloadAssignmentPdf } from "../../utils/assignmentPdfGenerator";
import "./StudentAssignments.css";

export default function StudentAssignments() {
  const navigate = useNavigate();

  const [assignments, setAssignments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [activeModalAssignment, setActiveModalAssignment] = useState(null);
  const [downloadSuccessMessage, setDownloadSuccessMessage] = useState(null);

  useEffect(() => {
    fetchAssignments();
  }, []);

  const fetchAssignments = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await getStudentAssignments();
      if (res.success && res.assignments) {
        setAssignments(res.assignments);
      } else {
        setAssignments([]);
      }
    } catch (err) {
      console.error("Failed to load student assignments:", err);
      setError("Unable to load assignments. Please check your network or login session.");
    } finally {
      setLoading(false);
    }
  };

  const handleDownload = (assignment) => {
    try {
      const formatted = {
        paperId: assignment.paperId,
        title: assignment.examName || assignment.subject || "Theory Assignment",
        subject: assignment.subject || "Academic Course",
        totalMarks: assignment.totalMarks || 0,
        totalQuestions: assignment.questions?.length || 0,
        instructions: assignment.duration || "Answer all questions in full detail.",
        questions: assignment.questions || [],
      };
      const filename = downloadAssignmentPdf(formatted);
      setDownloadSuccessMessage(`Downloaded ${filename} successfully.`);
      setTimeout(() => setDownloadSuccessMessage(null), 4000);
    } catch (err) {
      alert("Error generating PDF: " + err.message);
    }
  };

  return (
    <div className="student-assignments-page">
      <Navbar />

      <div className="student-assignments-shell">
        {/* TOP HEADER */}
        <div className="portal-header">
          <div className="header-left">
            <button
              type="button"
              className="back-btn"
              onClick={() => navigate("/student/dashboard")}
            >
              <ArrowLeft size={16} />
              <span>Dashboard</span>
            </button>
            <div>
              <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                <span className="section-pill purple">THEORY ASSIGNMENTS</span>
              </div>
              <h1>📑 Course Assignment Papers</h1>
              <p>Access, review descriptive question rubrics, and download assignment papers published by course instructors.</p>
            </div>
          </div>

          <button
            type="button"
            className="refresh-btn"
            onClick={fetchAssignments}
            disabled={loading}
          >
            <RefreshCw size={15} className={loading ? "spinner-icon" : ""} />
            <span>Refresh</span>
          </button>
        </div>

        {downloadSuccessMessage && (
          <div className="feedback-toast animate-fade-in">
            <CheckCircle2 size={16} />
            <span>{downloadSuccessMessage}</span>
          </div>
        )}

        {error && (
          <div className="feedback-toast error animate-fade-in">
            <AlertCircle size={16} />
            <span>{error}</span>
          </div>
        )}

        {/* MAIN CONTENT */}
        {loading ? (
          <div className="loading-state-container">
            <RefreshCw size={28} className="spinner-icon" />
            <p>Loading published assignments from academic faculty...</p>
          </div>
        ) : assignments.length === 0 ? (
          <div className="empty-assignments-card">
            <BookOpen size={48} className="empty-icon" />
            <h3>No Published Assignments Yet</h3>
            <p>
              Your instructors have not published any descriptive theory assignments at this moment. Check back soon or consult your faculty.
            </p>
          </div>
        ) : (
          <div className="assignments-grid">
            {assignments.map((paper) => {
              const qCount = paper.questions?.length || 0;
              const dateFormatted = paper.uploadedAt
                ? new Date(paper.uploadedAt).toLocaleDateString("en-US", {
                    month: "short",
                    day: "numeric",
                    year: "numeric",
                  })
                : "Active";

              return (
                <div key={paper.paperId} className="assignment-portal-card animate-fade-in">
                  <div className="card-top-row">
                    <span className="subject-badge">{paper.subject || "Academic Course"}</span>
                    <span className="date-badge">
                      <Calendar size={12} />
                      {dateFormatted}
                    </span>
                  </div>

                  <h3 className="card-title">
                    {paper.examName || `${paper.subject} Theory Assignment`}
                  </h3>

                  <div className="meta-pills-row">
                    <span className="meta-pill">
                      <Layers size={13} />
                      {qCount} Questions
                    </span>
                    <span className="meta-pill highlight">
                      <Award size={13} />
                      {paper.totalMarks || 0} Total Marks
                    </span>
                  </div>

                  <div className="paper-id-tag">
                    Paper ID: <span>{paper.paperId}</span>
                  </div>

                  <div className="card-actions-bar">
                    <button
                      type="button"
                      className="btn-card-read"
                      onClick={() => setActiveModalAssignment(paper)}
                    >
                      <Eye size={15} />
                      <span>View Questions</span>
                    </button>

                    <button
                      type="button"
                      className="btn-card-dl"
                      onClick={() => handleDownload(paper)}
                      title="Download PDF Assignment"
                    >
                      <Download size={15} />
                      <span>PDF</span>
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      {/* QUESTION PREVIEW MODAL */}
      {activeModalAssignment && (
        <div
          className="modal-backdrop"
          onClick={() => setActiveModalAssignment(null)}
        >
          <div
            className="assignment-modal-card animate-fade-in"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="modal-header">
              <div>
                <h2>{activeModalAssignment.examName || activeModalAssignment.subject}</h2>
                <div className="modal-sub">
                  Subject: <strong>{activeModalAssignment.subject}</strong> • Paper ID:{" "}
                  <strong>{activeModalAssignment.paperId}</strong> • Max Marks:{" "}
                  <strong>{activeModalAssignment.totalMarks}M</strong>
                </div>
              </div>
              <button
                type="button"
                className="modal-close"
                onClick={() => setActiveModalAssignment(null)}
              >
                ✕
              </button>
            </div>

            <div className="modal-scroll-body">
              <div className="instructions-box">
                <h4>Submission &amp; Format Instructions:</h4>
                <p>
                  {activeModalAssignment.duration ||
                    "Answer all theory questions with neat diagrams, clear component explanations, and proper module references."}
                </p>
              </div>

              <div className="modal-questions-stack">
                {activeModalAssignment.questions?.map((q, idx) => (
                  <div key={q.questionId || idx} className="modal-q-item">
                    <div className="modal-q-header">
                      <span className="modal-q-id">{q.questionId || `Q${idx + 1}`}</span>
                      <span className="modal-q-topic">{q.topic || "Syllabus Module"}</span>
                      <span className="modal-q-marks">{q.marks != null ? `${q.marks} Marks` : "5 Marks"}</span>
                    </div>

                    <div className="modal-q-text">{q.text}</div>

                    {q.explanation && (
                      <div className="modal-q-depth">
                        <strong>Expected Depth:</strong> {q.explanation}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            </div>

            <div className="modal-footer">
              <button
                type="button"
                className="btn-modal-dl"
                onClick={() => handleDownload(activeModalAssignment)}
              >
                <Download size={15} />
                <span>Download Official Assignment PDF</span>
              </button>
              <button
                type="button"
                className="btn-modal-close"
                onClick={() => setActiveModalAssignment(null)}
              >
                Close Preview
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
