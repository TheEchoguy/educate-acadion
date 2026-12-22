import { useState } from "react";
import { formatTopicHours, roundTopicHours } from "../syllabusScheduleUtils";

export default function StudentPublishedSyllabusSection({
  topics = [],
  versionNumber = null,
}) {
  const [expandedTopicIds, setExpandedTopicIds] = useState(new Set());
  const [searchQuery, setSearchQuery] = useState("");

  const completedTopicsCount = topics.filter((t) => t.status === "COMPLETED").length;
  const teachingCoveragePct = topics.length > 0 ? Math.round((completedTopicsCount / topics.length) * 100) : 0;

  const toggleExpand = (topicId) => {
    setExpandedTopicIds((prev) => {
      const next = new Set(prev);
      if (next.has(topicId)) next.delete(topicId);
      else next.add(topicId);
      return next;
    });
  };

  const filteredTopics = topics.filter((t) => {
    if (!searchQuery.trim()) return true;
    const q = searchQuery.toLowerCase();
    return (
      (t.topic && t.topic.toLowerCase().includes(q)) ||
      (t.unit && t.unit.toLowerCase().includes(q)) ||
      (t.description && t.description.toLowerCase().includes(q))
    );
  });

  // Group by Unit
  const unitsMap = {};
  filteredTopics.forEach((t) => {
    const u = t.unit || "General Topics";
    if (!unitsMap[u]) unitsMap[u] = [];
    unitsMap[u].push(t);
  });

  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 20 }}>
      {/* 1. TEACHING DELIVERY & REVISION PROGRESS SUMMARY CARD */}
      {topics.length > 0 && (
        <div
          style={{
            background: "linear-gradient(135deg, rgba(30, 27, 46, 0.95), rgba(15, 23, 42, 0.95))",
            border: "1px solid rgba(56, 189, 248, 0.25)",
            borderRadius: 14,
            padding: "16px 20px",
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            flexWrap: "wrap",
            gap: 16,
          }}
        >
          <div style={{ flex: 1, minWidth: 260 }}>
            <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 4 }}>
              <span style={{ fontSize: "1.1rem" }}>👨‍🏫</span>
              <span style={{ fontSize: "0.92rem", fontWeight: 700, color: "#ffffff" }}>
                Faculty Teaching Delivery Status
              </span>
              <span
                style={{
                  background: teachingCoveragePct === 100 ? "rgba(16, 185, 129, 0.2)" : "rgba(56, 189, 248, 0.2)",
                  color: teachingCoveragePct === 100 ? "#34d399" : "#38bdf8",
                  border: `1px solid ${teachingCoveragePct === 100 ? "rgba(16, 185, 129, 0.4)" : "rgba(56, 189, 248, 0.4)"}`,
                  padding: "2px 8px",
                  borderRadius: 12,
                  fontSize: "0.75rem",
                  fontWeight: 800,
                }}
              >
                {teachingCoveragePct}% Complete
              </span>
            </div>
            <p style={{ margin: "0 0 8px 0", fontSize: "0.8rem", color: "#94a3b8" }}>
              {completedTopicsCount} of {topics.length} topics taught &amp; verified by instructor {versionNumber ? `• Official Syllabus v${versionNumber}` : ""}
            </p>
            <div style={{ width: "100%", height: 6, background: "rgba(255, 255, 255, 0.08)", borderRadius: 3, overflow: "hidden" }}>
              <div
                style={{
                  width: `${teachingCoveragePct}%`,
                  height: "100%",
                  background: teachingCoveragePct === 100 ? "#10b981" : "linear-gradient(90deg, #0284c7, #38bdf8)",
                  borderRadius: 3,
                  transition: "width 0.4s ease",
                }}
              />
            </div>
          </div>
        </div>
      )}

      {/* SEARCH TOOLBAR */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", flexWrap: "wrap", gap: 12 }}>
        <input
          type="text"
          className="ssm-notes-input"
          style={{ width: 320 }}
          placeholder="Search published topics or units..."
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
        />

        <span style={{ fontSize: "0.82rem", color: "#94a3b8" }}>
          Showing {filteredTopics.length} of {topics.length} published topics
        </span>
      </div>

      {topics.length === 0 ? (
        <div className="ssm-empty-state">
          <div className="ssm-empty-icon">📭</div>
          <h3>No published syllabus available yet</h3>
          <p>Your instructor has not published an official syllabus version for this classroom yet. Please check back later.</p>
        </div>
      ) : Object.keys(unitsMap).length === 0 ? (
        <div className="ssm-empty-state">
          <p>No topics match your search criteria.</p>
        </div>
      ) : (
        Object.keys(unitsMap).map((unitName) => (
          <div key={unitName} className="ssm-unit-group">
            <div className="ssm-unit-header">
              <div className="ssm-unit-title">
                <span>📖</span> {unitName}
              </div>
              <span className="ssm-unit-count">{unitsMap[unitName].length} topics</span>
            </div>

            <div>
              {unitsMap[unitName].map((t) => {
                const isExpanded = expandedTopicIds.has(t.topicId || t.id);
                const topicId = t.topicId || t.id;
                const hasDetails = (t.learningObjectives && t.learningObjectives.length > 0) ||
                                   (t.learningResources && t.learningResources.length > 0) ||
                                   t.referenceMaterials;

                return (
                  <div key={topicId} className="ssm-topic-card">
                    <div className="ssm-topic-top-row">
                      <div style={{ flex: 1, minWidth: 240 }}>
                        <div style={{ display: "flex", alignItems: "center", gap: 10, flexWrap: "wrap", marginBottom: 4 }}>
                          <span className="ssm-topic-title">{t.topic}</span>

                          {/* Teacher Teaching Status */}
                          <span
                            className={`ssm-badge ssm-badge-${t.status ? t.status.toLowerCase().replace(/_/g, "-") : "not-started"}`}
                            title="Faculty teaching progress"
                          >
                            {t.status === "COMPLETED" ? "✓ " : t.status === "IN_PROGRESS" ? "⚡ " : ""}
                            Faculty: {t.status ? t.status.replace(/_/g, " ") : "NOT STARTED"}
                          </span>
                        </div>

                        {t.description && <div className="ssm-topic-desc">{t.description}</div>}

                        <div className="ssm-meta-tags-row" style={{ marginTop: 8 }}>
                          {t.estimatedHours && (
                            <span className="ssm-meta-pill">⏱️ {formatTopicHours(t.estimatedHours)} {roundTopicHours(t.estimatedHours) === 1 ? "hr" : "hrs"}</span>
                          )}
                          {t.plannedStartDate && (
                            <span className="ssm-meta-pill">
                              🗓️ {t.plannedStartDate} → {t.plannedCompletionDate || "TBD"}
                            </span>
                          )}
                          {t.learningObjectives?.length > 0 && (
                            <span className="ssm-meta-pill">🎯 {t.learningObjectives.length} objectives</span>
                          )}
                          {t.learningResources?.length > 0 && (
                            <span className="ssm-meta-pill">🔗 {t.learningResources.length} resources</span>
                          )}
                        </div>
                      </div>

                      {hasDetails && (
                        <div style={{ display: "flex", alignItems: "center" }}>
                          <button
                            type="button"
                            className="ssm-subtab-btn"
                            style={{ padding: "6px 12px", fontSize: "0.78rem" }}
                            onClick={() => toggleExpand(topicId)}
                          >
                            {isExpanded ? "Hide Details ▲" : "View Objectives & Links ▼"}
                          </button>
                        </div>
                      )}
                    </div>

                    {/* EXPANDED DETAILS: OBJECTIVES & SAFE EXTERNAL LINKS */}
                    {isExpanded && (
                      <div className="ssm-details-expand">
                        {t.learningObjectives?.length > 0 && (
                          <div>
                            <div style={{ fontSize: "0.78rem", fontWeight: 700, color: "#38bdf8", marginBottom: 4 }}>
                              🎯 Key Learning Objectives:
                            </div>
                            <ul className="ssm-objectives-list">
                              {t.learningObjectives.map((obj, i) => (
                                <li key={i}>{obj}</li>
                              ))}
                            </ul>
                          </div>
                        )}

                        {t.learningResources?.length > 0 && (
                          <div style={{ marginTop: 6 }}>
                            <div style={{ fontSize: "0.78rem", fontWeight: 700, color: "#38bdf8", marginBottom: 6 }}>
                              🔗 Learning Resources & Study Links:
                            </div>
                            <div className="ssm-resources-tags">
                              {t.learningResources.map((res, i) => (
                                <a
                                  key={i}
                                  href={res.url}
                                  target="_blank"
                                  rel="noopener noreferrer"
                                  className="ssm-resource-link"
                                  title={res.url}
                                >
                                  <span>↗</span> {res.label || res.url}
                                </a>
                              ))}
                            </div>
                          </div>
                        )}

                        {t.referenceMaterials && (
                          <div style={{ fontSize: "0.78rem", color: "#cbd5e1", marginTop: 4 }}>
                            <strong>Reference Materials:</strong> {t.referenceMaterials}
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        ))
      )}
    </div>
  );
}
