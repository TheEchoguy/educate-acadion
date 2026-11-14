package com.acadion.backend.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailSenderService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from}")
    private String from;

    public EmailSenderService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void sendOtpEmail(String to, String otp) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject("Acadion Account Verification - OTP");
            message.setText(
                    "Dear User,\n\n"
                            + "Thank you for registering on Acadion.\n\n"
                            + "Your One-Time Password (OTP) for account verification is:\n\n"
                            + "    " + otp + "\n\n"
                            + "This OTP is valid for 10 minutes.\n"
                            + "Please enter this OTP on the verification page to verify your institutional email address.\n\n"
                            + "If you did not initiate this request, please disregard this email.\n\n"
                            + "Best regards,\n"
                            + "Acadion Academic Portal"
            );
            mailSender.send(message);
            System.out.println("[EmailSenderService] Verification OTP successfully emailed to: " + to);
        } catch (Exception e) {
            System.err.println("[EmailSenderService] Failed to send OTP email to " + to + ": " + e.getMessage());
            System.out.println("==================================================");
            System.out.println("ACADION OTP FOR " + to + " : " + otp);
            System.out.println("==================================================");
        }
    }

    public void sendApprovalEmail(String to, String name, String role) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject("Acadion Account Approved - Welcome Aboard!");

            String displayName = (name != null && !name.trim().isEmpty()) ? name.trim() : "Acadion Member";
            String roleStr = (role != null && !role.trim().isEmpty()) ? role.trim() : "User";

            message.setText(
                    "Dear " + displayName + ",\n\n"
                            + "Great news! Your Acadion " + roleStr + " account has been reviewed and APPROVED by the Administrator.\n\n"
                            + "You can now log in to the Acadion Portal using your registered email and password:\n"
                            + "Portal URL: http://localhost:5173/login\n\n"
                            + "Account Details:\n"
                            + "• Name: " + displayName + "\n"
                            + "• Email: " + to + "\n"
                            + "• Role: " + roleStr + "\n"
                            + "• Status: Approved & Active\n\n"
                            + "Thank you for joining Acadion!\n\n"
                            + "Best regards,\n"
                            + "Acadion Administration Team"
            );
            mailSender.send(message);
            System.out.println("[EmailSenderService] Account Approval email successfully sent to: " + to);
        } catch (Exception e) {
            System.err.println("[EmailSenderService] Failed to send Approval email to " + to + ": " + e.getMessage());
        }
    }

    public void sendApprovalEmail(String to) {
        sendApprovalEmail(to, "User", null);
    }

    public void sendRejectEmail(String to, String name, String reason) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject("Acadion Registration Status - Update");

            String displayName = (name != null && !name.trim().isEmpty()) ? name.trim() : "Applicant";

            message.setText(
                    "Dear " + displayName + ",\n\n"
                            + "Thank you for your application to Acadion.\n\n"
                            + "After reviewing your registration, the Administrator has rejected the request.\n"
                            + (reason != null && !reason.trim().isEmpty() ? "Reason: " + reason.trim() + "\n\n" : "\n")
                            + "You may register again with verified institutional details or contact your institution administrator.\n\n"
                            + "Best regards,\n"
                            + "Acadion Administration Team"
            );
            mailSender.send(message);
            System.out.println("[EmailSenderService] Account Rejection email sent to: " + to);
        } catch (Exception e) {
            System.err.println("[EmailSenderService] Failed to send Reject email to " + to + ": " + e.getMessage());
        }
    }

    public void sendRejectEmail(String to) {
        sendRejectEmail(to, "Applicant", "Invalid or incomplete details");
    }

    public void sendEvaluationResultEmail(
            String toEmail,
            String studentName,
            String subjectName,
            Double totalMarks,
            Double maxMarks,
            java.util.List<com.acadion.backend.entity.StudentResponse.ResponseAnswer> answers,
            String teacherName
    ) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(toEmail);
            message.setSubject("Acadion: Evaluation Result for " + (subjectName != null ? subjectName : "Exam"));

            StringBuilder sb = new StringBuilder();
            sb.append("Dear ").append(studentName != null ? studentName : "Student").append(",\n\n");
            sb.append("Your response paper for '").append(subjectName != null ? subjectName : "Exam").append("' has been evaluated.\n\n");
            sb.append("---------------------------------------------\n");
            sb.append("Total Marks: ").append(totalMarks != null ? totalMarks : 0.0).append(" / ").append(maxMarks != null ? maxMarks : 0.0).append(" Marks\n");
            if (maxMarks != null && maxMarks > 0 && totalMarks != null) {
                double pct = Math.round((totalMarks / maxMarks) * 10000.0) / 100.0;
                sb.append("Percentage: ").append(pct).append("%\n");
            }
            sb.append("Evaluated By: ").append(teacherName != null ? teacherName : "Faculty Member").append("\n");
            sb.append("---------------------------------------------\n\n");
            sb.append("Question-wise Feedback & Scores:\n");

            if (answers != null && !answers.isEmpty()) {
                for (com.acadion.backend.entity.StudentResponse.ResponseAnswer ans : answers) {
                    sb.append("• ").append(ans.getQuestionId() != null ? ans.getQuestionId() : "Question").append(": ");
                    sb.append(ans.getMarksObtained() != null ? ans.getMarksObtained() : 0).append(" / ")
                      .append(ans.getMaxMarks() != null ? ans.getMaxMarks() : 5).append(" Marks");
                    if (ans.getFeedback() != null && !ans.getFeedback().trim().isEmpty()) {
                        sb.append(" - Feedback: ").append(ans.getFeedback().trim());
                    }
                    sb.append("\n");
                }
            }

            sb.append("\nYou can login to your Acadion Student Dashboard to view full analysis and performance predictions.\n\n");
            sb.append("Best regards,\nAcadion Examination & Analytics Portal");

            message.setText(sb.toString());
            mailSender.send(message);
        } catch (Exception e) {
            System.err.println("[EmailSenderService] Failed to send Evaluation email to " + toEmail + ": " + e.getMessage());
        }
    }

    public void sendSyllabusPublishedEmail(
            String toEmail,
            String studentName,
            String classroomName,
            int versionNumber,
            String versionTitle,
            String changeSummary,
            String teacherName
    ) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(toEmail);
            message.setSubject("Acadion: New Syllabus Published for " + (classroomName != null ? classroomName : "your classroom"));

            StringBuilder sb = new StringBuilder();
            sb.append("Dear ").append(studentName != null ? studentName : "Student").append(",\n\n");
            sb.append("A new syllabus version (v").append(versionNumber);
            if (versionTitle != null && !versionTitle.isBlank()) {
                sb.append(" - ").append(versionTitle.trim());
            }
            sb.append(") has been published for classroom '").append(classroomName != null ? classroomName : "your class").append("'.\n\n");

            if (changeSummary != null && !changeSummary.isBlank()) {
                sb.append("Change Summary:\n").append(changeSummary.trim()).append("\n\n");
            }
            sb.append("Published by: ").append(teacherName != null ? teacherName : "Faculty").append("\n\n");
            sb.append("Please log in to your Acadion student dashboard to review the updated syllabus topics and track your personal revision.\n\n");
            sb.append("Best regards,\nAcadion Syllabus Tracking");

            message.setText(sb.toString());
            mailSender.send(message);
        } catch (Exception e) {
            System.err.println("[EmailSenderService] Failed to send Syllabus Publication email to " + toEmail + ": " + e.getMessage());
        }
    }
}