package com.acadion.backend.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "student_ia_marks_records")
@CompoundIndexes({
        @CompoundIndex(name = "classroom_usn_ia_idx", def = "{'classroomId': 1, 'usn': 1, 'iaNumber': 1}", unique = true)
})
public class StudentIaMarksRecord {

    @Id
    private String id;

    @Indexed
    private String classroomId;

    @Indexed
    private String usn;

    private String studentName;

    /**
     * IA Number: 1, 2, or 3
     */
    private int iaNumber;

    /**
     * Sub-question marks: e.g. {"1a": 9.0, "1b": 10.0, "3a": 8.0, "3b": 8.0}
     */
    @Builder.Default
    private Map<String, Double> questionMarks = new HashMap<>();

    /**
     * Total marks scored in this IA test (out of 40.0)
     */
    private double totalMarks;

    /**
     * Module Mastery scores (Percentage 0-100% per module)
     * e.g. { 1: 95.0, 2: 80.0 }
     */
    @Builder.Default
    private Map<Integer, Double> moduleMastery = new HashMap<>();

    @Builder.Default
    private Map<String, String> attemptedChoiceGroups = new HashMap<>();

    @Builder.Default
    private Map<String, Double> maxMarksPerQuestion = new HashMap<>();

    /**
     * Whether marks have been confirmed and published to students by the teacher.
     * When false (DRAFT), marks are visible only to the teacher.
     */
    @Builder.Default
    private boolean published = false;

    /**
     * Attendance / classroom enrollment match status for the extracted marks row:
     * "P" = Present (matched an enrolled student USN in the classroom)
     * "A" = Absent / Not in classroom (extracted USN did not match any enrolled student)
     */
    @Builder.Default
    private String attendanceStatus = "P";

    /**
     * Whether this USN matches an active enrolled student in the classroom.
     */
    @Builder.Default
    private boolean enrolledInClassroom = true;

    private Instant publishedAt;

    @Builder.Default
    private Instant updatedAt = Instant.now();

    public boolean isPublished() {
        return published;
    }

    public void setPublished(boolean published) {
        this.published = published;
    }

    @com.fasterxml.jackson.annotation.JsonProperty("isPublished")
    public boolean getIsPublished() {
        return published;
    }

    @com.fasterxml.jackson.annotation.JsonProperty("isPublished")
    public void setIsPublished(boolean isPublished) {
        this.published = isPublished;
    }
}
