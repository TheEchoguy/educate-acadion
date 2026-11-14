import jsPDF from "jspdf";
import autoTable from "jspdf-autotable";

/**
 * Generates and downloads a clean, professional PDF for a Theory Assignment.
 *
 * @param {Object} assignment
 * @param {string} assignment.title
 * @param {string} assignment.subject
 * @param {string} assignment.paperId
 * @param {number} assignment.totalMarks
 * @param {number} assignment.totalQuestions
 * @param {string} assignment.instructions
 * @param {Array} assignment.questions
 */
export const downloadAssignmentPdf = (assignment) => {
  if (!assignment || !assignment.questions || assignment.questions.length === 0) {
    throw new Error("No question data available to generate assignment PDF.");
  }

  const doc = new jsPDF({
    orientation: "portrait",
    unit: "mm",
    format: "a4",
  });

  const pageWidth = doc.internal.pageSize.getWidth();
  const pageHeight = doc.internal.pageSize.getHeight();
  const margin = 18;
  const contentWidth = pageWidth - margin * 2;

  // Header Background Accent Strip
  doc.setFillColor(15, 44, 89); // Deep Acadion Navy
  doc.rect(0, 0, pageWidth, 28, "F");

  // Acadion Branding & Title in Header
  doc.setTextColor(255, 255, 255);
  doc.setFont("helvetica", "bold");
  doc.setFontSize(16);
  doc.text("ACADION EDUCATIONAL PLATFORM", margin, 12);

  doc.setFont("helvetica", "normal");
  doc.setFontSize(9);
  doc.setTextColor(203, 213, 225);
  doc.text("Automated Curriculum Evaluation & Theory Assignment Engine", margin, 18);

  doc.setFont("helvetica", "bold");
  doc.setFontSize(8);
  doc.setTextColor(253, 230, 138); // Warm gold badge
  doc.text("THEORY ASSIGNMENT", pageWidth - margin - 35, 12);

  // Assignment Title and Course Details
  let currentY = 38;

  doc.setTextColor(15, 23, 42); // Slate 900
  doc.setFont("helvetica", "bold");
  doc.setFontSize(15);
  const titleText = assignment.title || "Theory Assignment & Question Bank";
  doc.text(titleText, margin, currentY);
  currentY += 7;

  // Subject and Metadata Row
  doc.setFont("helvetica", "bold");
  doc.setFontSize(10);
  doc.setTextColor(37, 99, 235); // Royal Blue
  doc.text(`Course / Subject: ${assignment.subject || "Academic Course"}`, margin, currentY);

  doc.setFont("helvetica", "normal");
  doc.setFontSize(9);
  doc.setTextColor(100, 116, 139); // Slate 500
  const dateStr = new Date().toLocaleDateString("en-US", {
    year: "numeric",
    month: "short",
    day: "numeric",
  });
  doc.text(`Date: ${dateStr}`, pageWidth - margin - 30, currentY);
  currentY += 6;

  // Meta Badges Box
  doc.setFillColor(248, 250, 252); // Slate 50
  doc.setDrawColor(226, 232, 240); // Slate 200
  doc.roundedRect(margin, currentY, contentWidth, 12, 2, 2, "FD");

  doc.setFont("helvetica", "bold");
  doc.setFontSize(9);
  doc.setTextColor(51, 65, 85);
  doc.text(`Paper ID: ${assignment.paperId || "TH-ASSIGN"}`, margin + 4, currentY + 7.5);
  doc.text(`Total Questions: ${assignment.totalQuestions || assignment.questions.length}`, margin + 65, currentY + 7.5);
  doc.text(`Max Marks: ${assignment.totalMarks || 0} Marks`, margin + 120, currentY + 7.5);

  currentY += 18;

  // Instructions
  doc.setFont("helvetica", "bold");
  doc.setFontSize(9);
  doc.setTextColor(15, 23, 42);
  doc.text("Instructions for Students:", margin, currentY);
  currentY += 4.5;

  doc.setFont("helvetica", "normal");
  doc.setFontSize(8.5);
  doc.setTextColor(71, 85, 105);
  const instructions =
    assignment.instructions ||
    "1. Answer all questions with appropriate depth, architectural diagrams, and point-wise explanations.\n2. Marks allotted to each question are indicated on the right-hand side.\n3. Ensure high legibility, proper module citations, and structured answers.";
  const splitInstructions = doc.splitTextToSize(instructions, contentWidth);
  doc.text(splitInstructions, margin, currentY);

  currentY += splitInstructions.length * 4.5 + 4;

  // Divider Line
  doc.setDrawColor(203, 213, 225);
  doc.setLineWidth(0.4);
  doc.line(margin, currentY, pageWidth - margin, currentY);
  currentY += 4;

  // Table of Questions with autoTable
  const tableRows = assignment.questions.map((q, idx) => {
    const qNum = q.questionNumber || idx + 1;
    const qId = q.questionId || `Q${qNum}`;
    const marks = q.marks != null ? `${q.marks}M` : "5M";
    const topic = q.topic ? `[${q.topic}] ` : "";
    const questionFull = `${topic}${q.text || ""}\n${q.expectedAnswerDepth ? `(${q.expectedAnswerDepth})` : ""}`;
    return [qId, questionFull, marks];
  });

  autoTable(doc, {
    startY: currentY,
    head: [["Q.#", "Descriptive Theory Question & Scope", "Marks"]],
    body: tableRows,
    theme: "striped",
    headStyles: {
      fillColor: [15, 44, 89],
      textColor: [255, 255, 255],
      fontStyle: "bold",
      fontSize: 9,
      halign: "left",
    },
    columnStyles: {
      0: { cellWidth: 16, fontStyle: "bold", halign: "center" },
      1: { cellWidth: "auto", fontSize: 9 },
      2: { cellWidth: 20, fontStyle: "bold", halign: "center", textColor: [37, 99, 235] },
    },
    alternateRowStyles: {
      fillColor: [248, 250, 252],
    },
    margin: { left: margin, right: margin },
    didDrawPage: (data) => {
      // Footer on every page
      const pageCount = doc.internal.getNumberOfPages();
      doc.setFont("helvetica", "normal");
      doc.setFontSize(8);
      doc.setTextColor(148, 163, 184); // Slate 400
      doc.text(
        "Acadion Intelligent Curriculum Engine • Verified Academic Assignment Document",
        margin,
        pageHeight - 8
      );
      doc.text(
        `Page ${data.pageNumber} of ${pageCount}`,
        pageWidth - margin - 18,
        pageHeight - 8
      );
    },
  });

  // Safe Filename
  const safeTitle = (assignment.title || assignment.subject || "Theory_Assignment")
    .replace(/[^a-zA-Z0-9_-]/g, "_")
    .substring(0, 40);
  const filename = `${safeTitle}_${assignment.paperId || "ASSIGN"}.pdf`;

  doc.save(filename);
  return filename;
};
