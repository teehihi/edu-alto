package com.edualto.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edualto.analytics.repository.StudyReminderOutbox;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

@ExtendWith(MockitoExtension.class)
class StudyReminderMailTest {
    @Mock private StudyReminderOutbox outbox;
    @Mock private ObjectProvider<JavaMailSender> providers;

    private StudyReminderMail delivery(boolean smtp, boolean allowed) {
        return new StudyReminderMail(outbox, providers, smtp, allowed,
                "study@example.test", "EduAlto", "https://example.test/");
    }

    @Test
    void requiresBothMailSwitches() {
        var disabled = delivery(true, false);
        var noSmtp = delivery(false, true);
        assertThat(disabled.enabled()).isFalse();
        assertThat(noSmtp.enabled()).isFalse();
        disabled.dispatch(UUID.randomUUID());
        noSmtp.dispatch(UUID.randomUUID());
        verifyNoInteractions(providers, outbox);
    }

    @Test
    void rechecksEligibilityWhenClaimingAnApprovedMessage() {
        JavaMailSender smtp = mock(JavaMailSender.class);
        when(providers.getIfAvailable()).thenReturn(smtp);
        UUID id = UUID.randomUUID();
        when(outbox.claim(id)).thenReturn(true, false);
        when(outbox.recipient(id)).thenReturn(Optional.empty());
        var dispatcher = delivery(true, true);
        dispatcher.dispatch(id);
        dispatcher.dispatch(id);
        verify(outbox).finish(id, "UNAVAILABLE");
        verifyNoInteractions(smtp);
    }
}
