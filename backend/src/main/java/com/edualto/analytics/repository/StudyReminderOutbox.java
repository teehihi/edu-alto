package com.edualto.analytics.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StudyReminderOutbox {
    public record Recipient(String email, UUID courseId, UUID lessonId, String reason, Instant dueAt) {
    }

    private final JdbcTemplate jdbc;

    public StudyReminderOutbox(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<UUID> recoverApprovals() {
        // Never retry an ambiguous SMTP handoff. Only resume unclaimed, recent approvals.
        jdbc.update("""
                UPDATE study_reminders SET email_status = 'FAILED'
                WHERE (email_status = 'SENDING' AND claimed_at < now() - interval '10 minutes')
                   OR (email_status = 'QUEUED' AND reminded_at < now() - interval '1 day')
                """);
        return jdbc.queryForList("SELECT id FROM study_reminders WHERE email_status = 'QUEUED' ORDER BY reminded_at",
                UUID.class);
    }

    public boolean claim(UUID id) {
        return jdbc.update("""
                UPDATE study_reminders SET email_status = 'SENDING', claimed_at = clock_timestamp()
                WHERE id = ? AND email_status = 'QUEUED'
                """, id) == 1;
    }

    public Optional<Recipient> recipient(UUID id) {
        return jdbc.query("""
                SELECT u.email, sr.course_id, sr.lesson_id, sr.reason, sr.scheduled_due_at FROM study_reminders sr
                JOIN users u ON u.id = sr.student_id AND u.status = 'ACTIVE' AND u.email_verified_at IS NOT NULL
                JOIN users teacher ON teacher.id = sr.instructor_id AND teacher.status = 'ACTIVE'
                JOIN courses c ON c.id = sr.course_id AND c.instructor_id = sr.instructor_id AND c.status = 'PUBLISHED'
                JOIN enrollments e ON e.student_id = sr.student_id AND e.course_id = sr.course_id AND e.status = 'ACTIVE'
                LEFT JOIN lessons l ON l.id = sr.lesson_id AND l.status = 'PUBLISHED'
                LEFT JOIN sections s ON s.id = l.section_id AND s.course_id = c.id
                LEFT JOIN assignments a ON a.id = sr.assignment_id AND a.course_id = c.id AND a.status = 'PUBLISHED'
                LEFT JOIN quizzes q ON q.lesson_id = l.id
                WHERE sr.id = ? AND sr.email_status = 'SENDING' AND sr.reminded_at >= now() - interval '1 day'
                  AND EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                              WHERE ur.user_id = sr.student_id AND r.name = 'STUDENT')
                  AND EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                              WHERE ur.user_id = sr.instructor_id AND r.name = 'INSTRUCTOR')
                  AND NOT EXISTS (SELECT 1 FROM study_reminder_opt_outs o WHERE o.student_id = sr.student_id)
                  AND (
                    (sr.reason IN ('INSTRUCTOR','INACTIVE') AND s.id IS NOT NULL
                      AND NOT EXISTS (SELECT 1 FROM learning_progress p WHERE p.enrollment_id=e.id AND p.lesson_id=l.id))
                    OR (sr.reason='ASSIGNMENT_DUE' AND a.instructor_id=c.instructor_id
                      AND a.due_at=sr.scheduled_due_at AND a.due_at>now()
                      AND NOT EXISTS (SELECT 1 FROM assignment_submissions sub
                                      WHERE sub.assignment_id=a.id AND sub.student_id=e.student_id))
                    OR (sr.reason='QUIZ_DUE' AND s.id IS NOT NULL AND l.lesson_type='QUIZ'
                      AND q.due_at=sr.scheduled_due_at AND q.due_at>now()
                      AND NOT EXISTS (SELECT 1 FROM quiz_attempts qa WHERE qa.quiz_id=q.id
                                      AND qa.student_id=e.student_id AND qa.submitted_at>=e.enrolled_at))
                  )
                """, (rs, index) -> {
            var due = rs.getTimestamp("scheduled_due_at");
            return new Recipient(rs.getString("email"), rs.getObject("course_id", UUID.class),
                    rs.getObject("lesson_id", UUID.class), rs.getString("reason"),
                    due == null ? null : due.toInstant());
        }, id).stream().findFirst();
    }

    public void finish(UUID id, String status) {
        jdbc.update("UPDATE study_reminders SET email_status = ? WHERE id = ? AND email_status = 'SENDING'", status, id);
    }
}
