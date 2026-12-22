package com.edualto.admin;

import com.edualto.admin.service.InstructorApprovalEmail;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
import org.springframework.mail.javamail.JavaMailSender;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InstructorApprovalEmailTest {
    @Test
    void sendsApprovalMessageWhenMailIsEnabled() {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        JavaMailSender sender = mock(JavaMailSender.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        InstructorApprovalEmail listener = new InstructorApprovalEmail(provider, true, "no-reply@example.com", "EduAlto");
        listener.send(new InstructorApprovalEmail.Decision("instructor@example.com", true, null));
        verify(sender).send(any(MimeMessage.class));
    }

    @Test
    void rejectionEmailIncludesReason() throws Exception {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        JavaMailSender sender = mock(JavaMailSender.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        when(sender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        InstructorApprovalEmail listener = new InstructorApprovalEmail(provider, true, "no-reply@example.com", "EduAlto");
        listener.send(new InstructorApprovalEmail.Decision("instructor@example.com", false, "Thiếu thông tin"));
        ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(message.capture());
        assertThat(message.getValue().getContent().toString()).contains("Thiếu thông tin");
    }

    @Test
    void mailFailureDoesNotUndoDecision() {
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        JavaMailSender sender = mock(JavaMailSender.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        doThrow(new MailSendException("unavailable")).when(sender).send(any(MimeMessage.class));
        when(sender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        InstructorApprovalEmail listener = new InstructorApprovalEmail(provider, true, "no-reply@example.com", "EduAlto");
        assertThatCode(() -> listener.send(new InstructorApprovalEmail.Decision("instructor@example.com", false, "Thiếu thông tin")))
                .doesNotThrowAnyException();
    }
}
