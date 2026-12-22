package com.edualto.admin.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class InstructorApprovalEmail {
    public record Decision(String email, boolean approved, String reason) {}

    private static final Logger log = LoggerFactory.getLogger(InstructorApprovalEmail.class);
    private final JavaMailSender sender;
    private final String from;
    private final String senderName;

    public InstructorApprovalEmail(ObjectProvider<JavaMailSender> sender,
            @Value("${edualto.mail.enabled:false}") boolean enabled,
            @Value("${edualto.mail.from:no-reply@edualto.local}") String from,
            @Value("${edualto.mail.sender-name:EduAlto}") String senderName) {
        this.sender = enabled ? sender.getIfAvailable() : null;
        this.from = from;
        this.senderName = senderName;
    }

    @TransactionalEventListener
    public void send(Decision decision) {
        if (sender == null) {
            log.info("Không gửi thông báo duyệt giảng viên vì email chưa được bật.");
            return;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(from, senderName);
            helper.setTo(decision.email());
            helper.setSubject(decision.approved() ? "EduAlto - Tài khoản giảng viên đã được duyệt" : "EduAlto - Kết quả đăng ký giảng viên");
            helper.setText(decision.approved()
                ? "Xin chào,\n\nTài khoản giảng viên của bạn đã được phê duyệt. Bạn có thể đăng nhập EduAlto để sử dụng các chức năng giảng dạy.\n\nTrân trọng,\nEduAlto"
                : "Xin chào,\n\nYêu cầu đăng ký giảng viên của bạn chưa được phê duyệt.\n\nLý do: " + decision.reason() + "\n\nVui lòng liên hệ quản trị viên EduAlto để được hỗ trợ.\n\nTrân trọng,\nEduAlto");
            sender.send(message);
        } catch (MessagingException | UnsupportedEncodingException | RuntimeException exception) {
            log.error("Gửi email thông báo kết quả duyệt giảng viên thất bại.", exception);
        }
    }
}
