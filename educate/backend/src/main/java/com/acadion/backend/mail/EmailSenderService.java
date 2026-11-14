package com.acadion.backend.mail;

import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class EmailSenderService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:Acadion <studentquizportal01@gmail.com>}")
    private String from;

    @Value("${spring.mail.username:}")
    private String smtpUsername;

    public EmailSenderService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public boolean isConfigured() {
        return smtpUsername != null && !smtpUsername.trim().isEmpty();
    }

    private void setSafeFrom(MimeMessageHelper helper) throws Exception {
        String fromAddress = from;
        String personalName = "Acadion Portal";
        if (from != null && from.contains("<") && from.contains(">")) {
            personalName = from.substring(0, from.indexOf("<")).trim();
            fromAddress = from.substring(from.indexOf("<") + 1, from.indexOf(">")).trim();
        }
        if (personalName.isEmpty())
            personalName = "Acadion Portal";
        helper.setFrom(fromAddress, personalName);
    }

    public boolean sendOtpEmail(String to, String otp) {
        log.info("==================================================");
        log.info(">>> OTP GENERATED FOR: {}", to);
        log.info(">>> OTP CODE: {}", otp);
        log.info("==================================================");

        if (!isConfigured()) {
            log.warn(
                    ">>> [EMAIL SERVICE NOTICE] SMTP credentials (spring.mail.username / spring.mail.password) are not set. Offline OTP [{}] will be available via developer console / fallback.",
                    otp);
            return false;
        }

        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            setSafeFrom(helper);
            helper.setTo(to);
            helper.setSubject("Acadion — Account Verification OTP: " + otp);

            String htmlBody = "<div style=\"font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; max-width: 580px; margin: 0 auto; background-color: #ffffff; border: 1px solid #e2e8f0; border-radius: 12px; overflow: hidden; box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1);\">"
                    + "<div style=\"background: linear-gradient(135deg, #4f46e5 0%, #7c3aed 100%); padding: 32px 24px; text-align: center;\">"
                    + "<h1 style=\"color: #ffffff; margin: 0; font-size: 26px; font-weight: 700; letter-spacing: -0.5px;\">Acadion</h1>"
                    + "<p style=\"color: #e0e7ff; margin: 8px 0 0 0; font-size: 14px;\">Academic Intelligence & Assessment Ecosystem</p>"
                    + "</div>"
                    + "<div style=\"padding: 32px 24px;\">"
                    + "<h2 style=\"color: #1e293b; margin: 0 0 16px 0; font-size: 20px; font-weight: 600;\">Email Verification Code</h2>"
                    + "<p style=\"color: #475569; font-size: 15px; line-height: 1.6; margin: 0 0 24px 0;\">"
                    + "Thank you for registering on <strong>Acadion</strong>. Use the following One-Time Password (OTP) to complete your account verification:"
                    + "</p>"
                    + "<div style=\"text-align: center; margin: 28px 0;\">"
                    + "<div style=\"display: inline-block; background-color: #f1f5f9; border: 2px dashed #6366f1; border-radius: 10px; padding: 16px 36px;\">"
                    + "<span style=\"font-family: 'Courier New', monospace; font-size: 34px; font-weight: 800; letter-spacing: 8px; color: #4338ca;\">"
                    + otp + "</span>"
                    + "</div>"
                    + "<p style=\"color: #64748b; font-size: 13px; margin: 10px 0 0 0;\">⏱️ This code expires in <strong>10 minutes</strong>.</p>"
                    + "</div>"
                    + "<p style=\"color: #64748b; font-size: 14px; line-height: 1.5; margin: 24px 0 0 0;\">"
                    + "If you did not initiate this registration request, please disregard this message."
                    + "</p>"
                    + "</div>"
                    + "<div style=\"background-color: #f8fafc; padding: 20px 24px; border-top: 1px solid #e2e8f0; text-align: center;\">"
                    + "<p style=\"color: #94a3b8; font-size: 12px; margin: 0;\">Automated System Notification — Please do not reply directly to this email.</p>"
                    + "</div>"
                    + "</div>";

            String textBody = "Your OTP for Acadion account verification is: " + otp
                    + "\n\nThis OTP is valid for 10 minutes.\n\nBest regards,\nAcadion Ecosystem";

            helper.setText(textBody, htmlBody);
            mailSender.send(mimeMessage);
            log.info(">>> [EMAIL SERVICE] OTP successfully delivered via SMTP to: {}", to);
            return true;
        } catch (Exception e) {
            log.error(">>> [EMAIL SERVICE ERROR] Failed to send email via SMTP to {}: {}", to, e.getMessage());
            log.info(">>> [DEV FALLBACK] Use console OTP [{}] to complete verification.", otp);
            return false;
        }
    }

    public void sendApprovalEmail(String to) {
        if (!isConfigured())
            return;
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            setSafeFrom(helper);
            helper.setTo(to);
            helper.setSubject("Acadion — Account Approved ✅");
            helper.setText(
                    "Your Acadion account has been approved by admin.\n\nYou can now log in to the portal.",
                    "<div style=\"font-family: Arial, sans-serif; padding: 20px;\"><h2 style=\"color: #16a34a;\">Account Approved ✅</h2><p>Your Acadion account registration has been reviewed and approved by the Administrator.</p><p><a href=\"http://localhost:5173/login\" style=\"background-color: #4f46e5; color: #fff; padding: 10px 18px; border-radius: 6px; text-decoration: none;\">Log In to Acadion</a></p></div>");
            mailSender.send(mimeMessage);
            log.info("[EmailSenderService] Approval email dispatched to: {}", to);
        } catch (Exception e) {
            log.error("[EmailSenderService] Failed to send Approval email to {}: {}", to, e.getMessage());
        }
    }

    public void sendRejectEmail(String to) {
        if (!isConfigured())
            return;
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            setSafeFrom(helper);
            helper.setTo(to);
            helper.setSubject("Acadion — Registration Notice");
            helper.setText(
                    "Your Acadion registration has been declined by the administrator.\nPlease contact your department or register with verified institutional details.",
                    "<div style=\"font-family: Arial, sans-serif; padding: 20px;\"><h2 style=\"color: #dc2626;\">Registration Declined</h2><p>Your Acadion registration request was declined by the institutional administrator. Please register again with verified credentials or contact your department.</p></div>");
            mailSender.send(mimeMessage);
            log.info("[EmailSenderService] Reject email dispatched to: {}", to);
        } catch (Exception e) {
            log.error("[EmailSenderService] Failed to send Reject email to {}: {}", to, e.getMessage());
        }
    }

    public void sendEvaluationResultEmail(
            String toEmail,
            String studentName,
            String subjectName,
            Double totalMarks,
            Double maxMarks,
            java.util.List<com.acadion.backend.entity.StudentResponse.ResponseAnswer> answers,
            String teacherName) {
        if (!isConfigured())
            return;
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            setSafeFrom(helper);
            helper.setTo(toEmail);
            helper.setSubject("Acadion: Evaluation Result for " + (subjectName != null ? subjectName : "Exam"));

            StringBuilder sb = new StringBuilder();
            sb.append("Dear ").append(studentName != null ? studentName : "Student").append(",\n\n");
            sb.append("Your response paper for '").append(subjectName != null ? subjectName : "Exam")
                    .append("' has been evaluated.\n\n");
            sb.append("---------------------------------------------\n");
            sb.append("Total Marks: ").append(totalMarks != null ? totalMarks : 0.0).append(" / ")
                    .append(maxMarks != null ? maxMarks : 0.0).append(" Marks\n");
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

            sb.append(
                    "\nYou can login to your Acadion Student Dashboard to view full analysis and performance predictions.\n\n");
            sb.append("Best regards,\nAcadion Examination & Analytics Portal");

            helper.setText(sb.toString());
            mailSender.send(mimeMessage);
            log.info("[EmailSenderService] Evaluation email dispatched to: {}", toEmail);
        } catch (Exception e) {
            log.error("[EmailSenderService] Failed to send Evaluation email to {}: {}", toEmail, e.getMessage());
        }
    }

    public void sendSyllabusPublishedEmail(
            String toEmail,
            String studentName,
            String classroomName,
            int versionNumber,
            String versionTitle,
            String changeSummary,
            String teacherName) {
        if (!isConfigured())
            return;
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            setSafeFrom(helper);
            helper.setTo(toEmail);
            helper.setSubject("Acadion: New Syllabus Published for "
                    + (classroomName != null ? classroomName : "your classroom"));

            StringBuilder sb = new StringBuilder();
            sb.append("Dear ").append(studentName != null ? studentName : "Student").append(",\n\n");
            sb.append("A new syllabus version (v").append(versionNumber);
            if (versionTitle != null && !versionTitle.isBlank()) {
                sb.append(" - ").append(versionTitle.trim());
            }
            sb.append(") has been published for classroom '")
                    .append(classroomName != null ? classroomName : "your class").append("'.\n\n");

            if (changeSummary != null && !changeSummary.isBlank()) {
                sb.append("Change Summary:\n").append(changeSummary.trim()).append("\n\n");
            }
            sb.append("Published by: ").append(teacherName != null ? teacherName : "Faculty").append("\n\n");
            sb.append(
                    "Please log in to your Acadion student dashboard to review the updated syllabus topics and track your personal revision.\n\n");
            sb.append("Best regards,\nAcadion Syllabus Tracking");

            helper.setText(sb.toString());
            mailSender.send(mimeMessage);
            log.info("[EmailSenderService] Syllabus publication email dispatched to: {}", toEmail);
        } catch (Exception e) {
            log.error("[EmailSenderService] Failed to send Syllabus Publication email to {}: {}", toEmail,
                    e.getMessage());
        }
    }

    public String testEmailConnection(String to) {
        if (!isConfigured()) {
            return "ERROR: SMTP credentials (SPRING_MAIL_USERNAME / SPRING_MAIL_PASSWORD) are not set in application-local.properties.";
        }
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            setSafeFrom(helper);
            helper.setTo(to);
            helper.setSubject("Acadion — SMTP Delivery Test ✅");
            helper.setText(
                    "Hello,\n\nThis is a confirmation test email from Acadion. Your SMTP mail service is connected and working perfectly!\n\nBest regards,\nAcadion Platform",
                    "<div style=\"font-family: Arial, sans-serif; padding: 24px; border: 1px solid #4f46e5; border-radius: 8px;\"><h2 style=\"color: #4f46e5;\">Acadion SMTP Verified ✅</h2><p>Your mail server is configured properly and delivering messages successfully!</p></div>");
            mailSender.send(mimeMessage);
            return "SUCCESS: Test email successfully delivered to " + to;
        } catch (Exception e) {
            log.error("[EmailSenderService] SMTP Test failed: {}", e.getMessage(), e);
            return "ERROR: " + e.getMessage();
        }
    }
}
