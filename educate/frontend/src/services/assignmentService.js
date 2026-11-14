import API from "../api/axiosConfig";

/**
 * Generate a theory assignment using OpenRouter AI or deterministic engine.
 */
export const generateAssignment = async (payload, file = null) => {
  if (file) {
    const formData = new FormData();
    formData.append("file", file);
    formData.append("title", payload.title || "");
    formData.append("subject", payload.subject || "");
    formData.append("notesText", payload.notesText || "");
    formData.append("totalQuestions", payload.totalQuestions || 8);
    formData.append("difficulty", payload.difficulty || "MEDIUM");
    formData.append("instructions", payload.instructions || "");
    formData.append("semester", payload.semester || "5th Sem");
    formData.append("createdBy", payload.createdBy || "");
    formData.append("mock", Boolean(payload.mock));

    if (payload.marksDistribution && payload.marksDistribution.length > 0) {
      // Append as JSON part for complex object
      const jsonBlob = new Blob([JSON.stringify(payload)], { type: "application/json" });
      formData.append("request", jsonBlob);
    }

    const response = await API.post("/assignment-generator/generate", formData, {
      headers: { "Content-Type": "multipart/form-data" },
    });
    return response.data;
  }

  const response = await API.post("/assignment-generator/generate", payload);
  return response.data;
};

/**
 * Extract text from an uploaded document (PDF, DOCX, TXT).
 */
export const extractNotesText = async (file) => {
  const formData = new FormData();
  formData.append("file", file);

  const response = await API.post("/assignment-generator/extract-notes", formData, {
    headers: { "Content-Type": "multipart/form-data" },
  });
  return response.data;
};

/**
 * Regenerate an individual theory question.
 */
export const regenerateTheoryQuestion = async (payload) => {
  const response = await API.post("/assignment-generator/regenerate-question", payload);
  return response.data;
};

/**
 * Save reviewed assignment as a Draft.
 */
export const saveAssignmentDraft = async (assignmentData, teacherEmail) => {
  const url = teacherEmail
    ? `/assignment-generator/draft?teacherEmail=${encodeURIComponent(teacherEmail)}`
    : "/assignment-generator/draft";
  const response = await API.post(url, assignmentData);
  return response.data;
};

/**
 * Publish an assignment so students can access it.
 */
export const publishAssignment = async (paperId, teacherEmail) => {
  const url = teacherEmail
    ? `/assignment-generator/publish/${encodeURIComponent(paperId)}?teacherEmail=${encodeURIComponent(teacherEmail)}`
    : `/assignment-generator/publish/${encodeURIComponent(paperId)}`;
  const response = await API.post(url);
  return response.data;
};

/**
 * Unpublish an assignment back to draft status.
 */
export const unpublishAssignment = async (paperId, teacherEmail) => {
  const url = teacherEmail
    ? `/assignment-generator/unpublish/${encodeURIComponent(paperId)}?teacherEmail=${encodeURIComponent(teacherEmail)}`
    : `/assignment-generator/unpublish/${encodeURIComponent(paperId)}`;
  const response = await API.post(url);
  return response.data;
};

/**
 * Get all assignments created by the current teacher.
 */
export const getTeacherAssignments = async (teacherEmail) => {
  const url = teacherEmail
    ? `/assignment-generator/teacher-assignments?teacherEmail=${encodeURIComponent(teacherEmail)}`
    : "/assignment-generator/teacher-assignments";
  const response = await API.get(url);
  return response.data;
};

/**
 * Get all published assignments visible to students.
 */
export const getStudentAssignments = async () => {
  const response = await API.get("/assignment-generator/student-assignments");
  return response.data;
};

/**
 * Get single assignment details by paperId.
 */
export const getAssignmentById = async (paperId) => {
  const response = await API.get(`/assignment-generator/paper/${encodeURIComponent(paperId)}`);
  return response.data;
};
