package com.edualto.analytics.service;

import com.edualto.analytics.dto.InstructorAtRiskStudentDto;
import com.edualto.analytics.dto.StudySupport;
import com.edualto.analytics.repository.StudySupportRepository;
import com.edualto.analytics.repository.StudySupportRepository.Evidence;
import com.edualto.common.exception.BusinessException;
import com.edualto.notification.domain.NotificationType;
import com.edualto.notification.service.RealtimeNotificationService;
import com.edualto.user.service.UserService;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StudySupportService {
    private static final Duration COOLDOWN = Duration.ofDays(7);
    static final String SUBJECT = "Lời nhắn từ giảng viên của bạn";
    static final String MESSAGE = "Khi thuận tiện, bạn hãy dành vài phút để học tiếp. "
            + "Nếu có phần nào chưa rõ, bạn có thể nhắn cho giảng viên để được hỗ trợ.";

    private final StudySupportRepository repository;
    private final UserService users;
    private final RealtimeNotificationService notifications;
    private final StudyReminderMail mail;
    private final ApplicationEventPublisher events;

    public StudySupportService(StudySupportRepository repository, UserService users,
            RealtimeNotificationService notifications, StudyReminderMail mail, ApplicationEventPublisher events) {
        this.repository = repository;
        this.users = users;
        this.notifications = notifications;
        this.mail = mail;
        this.events = events;
    }

    public StudySupport.Overview overview(UUID student) {
        users.requireActiveStudent(student);
        StudySupport.Suggestion suggestion = repository.suggestion(student).map(row -> new StudySupport.Suggestion(
                row.courseId(), row.courseTitle(), row.lessonId(), row.lessonTitle(),
                lessonLink(row.courseId(), row.lessonId()), row.completed(), row.total(), row.daysInactive(),
                row.lastActivity() != null, row.remindedAt())).orElse(null);
        return new StudySupport.Overview(repository.optedOut(student), suggestion);
    }

    @Transactional
    public StudySupport.EmailPreference preference(UUID student, boolean optedOut) {
        users.requireActiveStudent(student);
        repository.setOptOut(student, optedOut);
        return new StudySupport.EmailPreference(optedOut);
    }

    public List<InstructorAtRiskStudentDto> roster(UUID instructor, UUID course) {
        return repository.roster(instructor, course).stream().map(row -> {
            StudySupport.Status support = status(row);
            String badge = switch (support.status()) {
                case "RETURNED" -> "Đã quay lại học";
                case "REMINDED" -> "Đã nhắc";
                default -> "Chưa nhắc";
            };
            return new InstructorAtRiskStudentDto(row.studentId(), row.studentName(), row.studentEmail(),
                    row.courseId(), row.courseTitle(), badge, evidence(row), row.daysInactive(), row.enrolledAt(), support);
        }).toList();
    }

    private String evidence(Evidence row) {
        if (row.daysInactive() >= 5) {
            return row.lastActivity() == null ? "Chưa bắt đầu sau " + row.daysInactive() + " ngày"
                    : row.daysInactive() + " ngày chưa học";
        }
        if (row.failedQuiz()) return "Có bài trắc nghiệm chưa đạt";
        if (row.lowAssignment()) return "Điểm bài tập trung bình dưới 50%";
        return "Đã hoàn thành " + row.completed() + "/" + row.total() + " bài";
    }

    public StudySupport.Preview preview(UUID instructor, UUID course, UUID student) {
        users.requireActiveInstructor(instructor);
        Evidence row = current(instructor, course, student);
        if (!row.eligible() && row.reminderId() == null) throw unavailable();
        return previewFor(instructor, row);
    }

    @Transactional
    public StudySupport.Status approve(UUID instructor, UUID course, UUID student, StudySupport.Approval approval) {
        users.requireActiveInstructor(instructor);
        if (!approval.approved() || approval.previewId() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "APPROVAL_REQUIRED", "Vui lòng xem và duyệt lời nhắc.");
        }
        if (!repository.lockEnrollment(instructor, course, student)) throw unavailable();
        Evidence row = current(instructor, course, student);
        // Replaying the exact approval after a lost response returns the original outcome.
        if (approval.previewId().equals(row.reminderId())) return status(row);
        StudySupport.Preview preview = previewFor(instructor, row);
        if (!preview.support().canSend() || !approval.previewId().equals(preview.previewId())) {
            throw new BusinessException(HttpStatus.CONFLICT, "REMINDER_CHANGED",
                    "Lời nhắc đã thay đổi hoặc chưa đến lúc nhắc lại. Vui lòng tải lại danh sách.");
        }

        boolean enqueue = canEmail(row);
        String delivery = enqueue ? "QUEUED" : "UNAVAILABLE";
        Instant sent = repository.insert(preview.previewId(), instructor, row, delivery);
        notifications.sendNotification(student, NotificationType.SYSTEM, SUBJECT, MESSAGE,
                lessonLink(course, row.lessonId()));
        if (enqueue) events.publishEvent(new StudyReminderMail.Approved(preview.previewId()));
        return new StudySupport.Status("REMINDED", delivery, sent, null, sent.plus(COOLDOWN), false);
    }

    private Evidence current(UUID instructor, UUID course, UUID student) {
        return repository.current(instructor, course, student).orElseThrow(this::unavailable);
    }

    private BusinessException unavailable() {
        return new BusinessException(HttpStatus.NOT_FOUND, "REMINDER_UNAVAILABLE",
                "Không tìm thấy lượt ghi danh phù hợp để hỗ trợ.");
    }

    private boolean canEmail(Evidence row) {
        return !row.optedOut() && mail.enabled();
    }

    private StudySupport.Preview previewFor(UUID instructor, Evidence row) {
        StudySupport.Status status = status(row);
        // A version identifier, never an authorization credential. Approval rechecks access under lock.
        String version = instructor + "|" + row.enrollmentId() + "|" + row.reminderId() + "|" + row.lessonId()
                + "|" + row.lessonTitle() + "|" + row.courseTitle() + "|" + SUBJECT + "|" + MESSAGE + "|" + canEmail(row);
        UUID id = UUID.nameUUIDFromBytes(version.getBytes(StandardCharsets.UTF_8));
        return new StudySupport.Preview(SUBJECT, MESSAGE, row.lessonTitle(), id, status);
    }

    private StudySupport.Status status(Evidence row) {
        Instant sent = row.remindedAt();
        Instant returned = sent != null && row.lastActivity() != null && row.lastActivity().isAfter(sent)
                ? row.lastActivity() : null;
        Instant next = sent == null ? null : sent.plus(COOLDOWN);
        boolean canSend = row.eligible() && (next == null || !Instant.now().isBefore(next));
        String delivery = row.emailStatus();
        if (delivery == null || canSend) delivery = canEmail(row) ? "READY" : "UNAVAILABLE";
        if ("SENDING".equals(delivery)) delivery = "QUEUED";
        return new StudySupport.Status(sent == null ? "NOT_SENT" : returned == null ? "REMINDED" : "RETURNED",
                delivery, sent, returned, next, canSend);
    }

    static String lessonLink(UUID course, UUID lesson) {
        return "/learning/lessons/" + lesson + "?courseId=" + course;
    }
}
