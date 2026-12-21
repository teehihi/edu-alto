package com.edualto.analytics.service;

import com.edualto.analytics.repository.AutomaticStudyReminderRepository;
import com.edualto.notification.domain.NotificationType;
import com.edualto.notification.service.RealtimeNotificationService;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(prefix = "edualto.study-reminders", name = "automatic-enabled", havingValue = "true",
        matchIfMissing = true)
public class AutomaticStudyReminders {
    private static final int BATCH_SIZE = 25;

    private final AutomaticStudyReminderRepository repository;
    private final RealtimeNotificationService notifications;
    private final StudyReminderMail mail;
    private final ApplicationEventPublisher events;

    public AutomaticStudyReminders(AutomaticStudyReminderRepository repository,
            RealtimeNotificationService notifications, StudyReminderMail mail, ApplicationEventPublisher events) {
        this.repository = repository;
        this.notifications = notifications;
        this.mail = mail;
        this.events = events;
    }

    @Scheduled(initialDelay = 600_000, fixedDelay = 900_000)
    @Transactional
    public void scan() {
        scanAt(Instant.now());
    }

    void scanAt(Instant now) {
        if (!repository.acquireBatchLock()) return;
        for (var row : repository.candidates(now, BATCH_SIZE)) {
            UUID id = UUID.randomUUID();
            if (!repository.insert(id, row, mail.enabled(), now)) continue;
            var copy = StudyReminderCopy.forReason(row.reason(), row.courseId(), row.lessonId(), row.dueAt());
            notifications.sendNotification(row.studentId(), NotificationType.SYSTEM, copy.title(), copy.body(), copy.link());
            if (mail.enabled()) events.publishEvent(new StudyReminderMail.Approved(id));
        }
    }
}
