package com.edualto.analytics.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AutomaticStudyReminderRepository {
    public record Candidate(UUID studentId, UUID courseId, UUID instructorId, UUID lessonId,
            UUID assignmentId, String reason, String key, Instant dueAt) {
    }

    private final JdbcTemplate jdbc;

    public AutomaticStudyReminderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean acquireBatchLock() {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(340198237)", Boolean.class));
    }

    public List<Candidate> candidates(Instant time, int limit) {
        String sql = """
                WITH clock AS (SELECT CAST(? AS timestamptz) AS t),
                scope AS (
                    SELECT e.student_id, e.course_id, c.instructor_id, e.enrolled_at
                    FROM enrollments e
                    JOIN courses c ON c.id=e.course_id AND c.status='PUBLISHED'
                    JOIN users u ON u.id=e.student_id AND u.status='ACTIVE'
                    JOIN users teacher ON teacher.id=c.instructor_id AND teacher.status='ACTIVE'
                    WHERE e.status='ACTIVE' AND e.student_id<>c.instructor_id
                      AND EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
                                  WHERE ur.user_id=e.student_id AND r.name='STUDENT')
                      AND NOT EXISTS (
                        SELECT 1 FROM study_reminders sr, clock
                        WHERE sr.student_id=e.student_id AND sr.reminded_at > clock.t - INTERVAL '24 hours')
                ), deadline_candidates AS (
                    SELECT sc.student_id, sc.course_id, sc.instructor_id,
                           NULL::uuid AS lesson_id, a.id AS assignment_id,
                           'ASSIGNMENT_DUE' AS reason, a.id::text AS target_key, a.due_at
                    FROM scope sc JOIN assignments a ON a.course_id=sc.course_id
                    CROSS JOIN clock
                    WHERE a.status='PUBLISHED' AND a.instructor_id=sc.instructor_id
                      AND a.due_at > clock.t AND a.due_at <= clock.t + INTERVAL '24 hours'
                      AND NOT EXISTS (SELECT 1 FROM assignment_submissions sub
                                      WHERE sub.assignment_id=a.id AND sub.student_id=sc.student_id)
                    UNION ALL
                    SELECT sc.student_id, sc.course_id, sc.instructor_id,
                           l.id, NULL::uuid, 'QUIZ_DUE', q.id::text, q.due_at
                    FROM scope sc JOIN sections s ON s.course_id=sc.course_id
                    JOIN lessons l ON l.section_id=s.id AND l.status='PUBLISHED' AND l.lesson_type='QUIZ'
                    JOIN quizzes q ON q.lesson_id=l.id
                    CROSS JOIN clock
                    WHERE q.due_at > clock.t AND q.due_at <= clock.t + INTERVAL '24 hours'
                      AND NOT EXISTS (SELECT 1 FROM quiz_attempts qa WHERE qa.quiz_id=q.id
                                      AND qa.student_id=sc.student_id AND qa.submitted_at>=sc.enrolled_at)
                ), activity_metrics AS (
                    SELECT sc.*, lessons.next_id,
                           GREATEST(sc.enrolled_at, progress.completed_at, interactions.studied_at,
                                    attempts.submitted_at, submissions.submitted_at) AS last_study
                    FROM scope sc
                    JOIN enrollments en ON en.student_id=sc.student_id AND en.course_id=sc.course_id
                    CROSS JOIN LATERAL (
                        SELECT l.id AS next_id FROM sections s
                        JOIN lessons l ON l.section_id=s.id AND l.status='PUBLISHED'
                        WHERE s.course_id=sc.course_id AND l.lesson_type IN ('TEXT','VIDEO','QUIZ')
                          AND NOT EXISTS (SELECT 1 FROM learning_progress p WHERE p.enrollment_id=en.id AND p.lesson_id=l.id)
                        ORDER BY s.position,l.position,l.id LIMIT 1
                    ) lessons
                    CROSS JOIN LATERAL (
                        SELECT MAX(completed_at) AS completed_at FROM learning_progress WHERE enrollment_id=en.id
                    ) progress
                    CROSS JOIN LATERAL (
                        SELECT MAX(LEAST(act.occurred_at,act.created_at)) AS studied_at
                        FROM learning_activities act, clock
                        WHERE act.student_id=sc.student_id AND act.course_id=sc.course_id
                          AND act.occurred_at BETWEEN sc.enrolled_at AND clock.t
                          AND ((act.activity_type='LESSON_VIEWED' AND act.metadata->>'reading_time_seconds' ~ '^[1-9][0-9]*$')
                            OR (act.activity_type='VIDEO_WATCHED' AND act.metadata->>'duration_seconds' ~ '^[1-9][0-9]*$'))
                    ) interactions
                    CROSS JOIN LATERAL (
                        SELECT MAX(qa.submitted_at) AS submitted_at
                        FROM quiz_attempts qa JOIN quizzes q ON q.id=qa.quiz_id
                        JOIN lessons l ON l.id=q.lesson_id JOIN sections s ON s.id=l.section_id
                        WHERE qa.student_id=sc.student_id AND s.course_id=sc.course_id
                    ) attempts
                    CROSS JOIN LATERAL (
                        SELECT MAX(sub.submitted_at) AS submitted_at FROM assignment_submissions sub
                        JOIN assignments a ON a.id=sub.assignment_id
                        WHERE sub.student_id=sc.student_id AND a.course_id=sc.course_id
                    ) submissions
                    WHERE sc.enrolled_at <= (SELECT t FROM clock) - INTERVAL '7 days'
                      AND NOT EXISTS (SELECT 1 FROM certificates cert
                                      WHERE cert.student_id=sc.student_id AND cert.course_id=sc.course_id)
                ), all_candidates AS (
                    SELECT *, 0 AS priority FROM deadline_candidates
                    UNION ALL
                    SELECT am.student_id,am.course_id,am.instructor_id,am.next_id,NULL::uuid,
                           'INACTIVE', EXTRACT(epoch FROM am.last_study)::text,NULL::timestamptz,1
                    FROM activity_metrics am CROSS JOIN clock
                    WHERE am.last_study <= clock.t - INTERVAL '7 days'
                      AND am.last_study > clock.t - INTERVAL '30 days'
                ), keyed AS (
                    SELECT *, concat(reason, ':', student_id, ':', course_id, ':', target_key) AS reminder_key
                    FROM all_candidates
                )
                SELECT * FROM (
                    SELECT DISTINCT ON (student_id) * FROM keyed
                    WHERE NOT EXISTS (SELECT 1 FROM study_reminders sr WHERE sr.automatic_key=keyed.reminder_key)
                    ORDER BY student_id,priority,due_at NULLS LAST,course_id,target_key
                ) selected
                ORDER BY priority,due_at NULLS LAST,student_id LIMIT ?
                """;
        return jdbc.query(sql, (rs, i) -> {
            Timestamp due = rs.getTimestamp("due_at");
            return new Candidate(rs.getObject("student_id", UUID.class), rs.getObject("course_id", UUID.class),
                    rs.getObject("instructor_id", UUID.class), rs.getObject("lesson_id", UUID.class),
                    rs.getObject("assignment_id", UUID.class), rs.getString("reason"), rs.getString("reminder_key"),
                    due == null ? null : due.toInstant());
        }, Timestamp.from(time), limit);
    }

    public boolean insert(UUID id, Candidate row, boolean canSendEmail, Instant now) {
        return jdbc.update("""
                INSERT INTO study_reminders
                    (id,student_id,course_id,instructor_id,lesson_id,assignment_id,reason,
                     automatic_key,scheduled_due_at,reminded_at,email_status)
                SELECT ?,e.student_id,e.course_id,c.instructor_id,?,?,?,?,?,?,CASE WHEN ? AND NOT EXISTS
                    (SELECT 1 FROM study_reminder_opt_outs WHERE student_id=e.student_id)
                    THEN 'QUEUED' ELSE 'UNAVAILABLE' END
                FROM enrollments e JOIN courses c ON c.id=e.course_id AND c.status='PUBLISHED'
                JOIN users u ON u.id=e.student_id AND u.status='ACTIVE'
                WHERE e.student_id=? AND e.course_id=? AND c.instructor_id=? AND e.status='ACTIVE'
                  AND NOT EXISTS (SELECT 1 FROM study_reminders sr WHERE sr.student_id=e.student_id
                                  AND sr.reminded_at > CAST(? AS timestamptz) - INTERVAL '24 hours')
                ON CONFLICT DO NOTHING
                """, id, row.lessonId(), row.assignmentId(), row.reason(), row.key(),
                row.dueAt() == null ? null : Timestamp.from(row.dueAt()), Timestamp.from(now), canSendEmail,
                row.studentId(), row.courseId(), row.instructorId(), Timestamp.from(now)) == 1;
    }
}
