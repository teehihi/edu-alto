package com.edualto.analytics.service;

import com.edualto.analytics.repository.StudyReminderOutbox;
import com.edualto.analytics.repository.StudyReminderOutbox.Recipient;
import jakarta.annotation.PreDestroy;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class StudyReminderMail {
    public record Approved(UUID reminderId) {
    }

    private final StudyReminderOutbox outbox;
    private final JavaMailSender sender;
    private final String from;
    private final String senderName;
    private final String web;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("study-reminder-mail").factory());

    public StudyReminderMail(StudyReminderOutbox outbox, ObjectProvider<JavaMailSender> mail,
            @Value("${edualto.mail.enabled:false}") boolean smtp,
            @Value("${edualto.mail.study-reminders-enabled:true}") boolean enabled,
            @Value("${edualto.mail.from}") String from, @Value("${edualto.mail.sender-name}") String senderName,
            @Value("${edualto.frontend-url}") String web) {
        this.outbox = outbox;
        this.sender = smtp && enabled ? mail.getIfAvailable() : null;
        this.from = from;
        this.senderName = senderName;
        this.web = web.replaceAll("/+$", "");
    }

    public boolean enabled() {
        return sender != null;
    }

    @PreDestroy
    void close() {
        executor.shutdown();
    }

    // Only explicit instructor approvals can enter the outbox. No scheduled learner scan.
    @TransactionalEventListener
    public void enqueue(Approved event) {
        if (enabled()) executor.execute(() -> dispatch(event.reminderId()));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void resumeApproved() {
        if (enabled()) executor.execute(() -> outbox.recoverApprovals().forEach(this::dispatch));
    }

    void dispatch(UUID id) {
        if (!enabled() || !outbox.claim(id)) return;
        try {
            Recipient recipient = outbox.recipient(id).orElse(null);
            if (recipient == null) {
                outbox.finish(id, "UNAVAILABLE");
                return;
            }
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
            helper.setFrom(from, senderName);
            helper.setTo(new InternetAddress(recipient.email(), true));
            var copy = StudyReminderCopy.forReason(recipient.reason(), recipient.courseId(), recipient.lessonId(),
                    recipient.dueAt());
            helper.setSubject(copy.title());
            helper.setText("""
                    Chào bạn,

                    %s

                    Mở EduAlto
                    %s%s

                    Bạn có thể tắt email nhắc học tại trang Tổng quan
                    %s/learning#early-support-email

                    Thân mến,
                    EduAlto
                    """.formatted(copy.body(), web, copy.link(), web));
            sender.send(message);
        } catch (MessagingException | UnsupportedEncodingException | RuntimeException failure) {
            // SMTP exceptions can include a recipient address. Never log their text.
            outbox.finish(id, "FAILED");
            return;
        }
        outbox.finish(id, "SENT");
    }
}
