package com.edualto.analytics.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StudySupportRepository {
    public record Evidence(UUID enrollmentId, UUID studentId, String studentName, String studentEmail,
                           UUID courseId, String courseTitle, UUID lessonId, String lessonTitle, int total,
                           int completed, Instant enrolledAt, Instant lastActivity, int daysInactive,
                           boolean failedQuiz, boolean lowAssignment, boolean eligible, UUID reminderId,
                           Instant remindedAt, String emailStatus, boolean optedOut) {
    }

    // The same scope and evidence drive the learner card, instructor list and approval recheck.
    // Only time spent studying or a recorded submission/completion counts as a return.
    private static final String EVIDENCE = """
            WITH evidence AS (
                SELECT e.id AS enrollment_id, e.student_id, u.full_name, u.email, e.course_id, c.title,
                       e.enrolled_at, lessons.total, lessons.completed, lessons.next_id, next_lesson.title AS next_title,
                       lessons.failed_quiz, COALESCE(tasks.low_score, false) AS low_assignment,
                       GREATEST(lessons.completed_at, lessons.attempted_at, study.studied_at, tasks.submitted_at) AS activity,
                       latest.id AS reminder_id, latest.reminded_at, latest.email_status, opt.student_id IS NOT NULL AS opted_out,
                       cert.id IS NOT NULL AS certified
                FROM enrollments e
                JOIN courses c ON c.id = e.course_id AND c.status = 'PUBLISHED'
                JOIN users u ON u.id = e.student_id AND u.status = 'ACTIVE'
                LEFT JOIN study_reminder_opt_outs opt ON opt.student_id = e.student_id
                LEFT JOIN certificates cert ON cert.student_id = e.student_id AND cert.course_id = e.course_id
                LEFT JOIN LATERAL (
                    SELECT id, reminded_at, email_status FROM study_reminders sr
                    WHERE sr.student_id = e.student_id AND sr.course_id = e.course_id
                    ORDER BY sr.reminded_at DESC LIMIT 1
                ) latest ON true
                CROSS JOIN LATERAL (
                    SELECT COUNT(*) AS total, COUNT(p.id) AS completed, MAX(p.completed_at) AS completed_at,
                           MAX(attempts.last_attempt) AS attempted_at,
                           COALESCE(BOOL_OR(attempts.failed AND p.id IS NULL), false) AS failed_quiz,
                           (ARRAY_AGG(l.id ORDER BY COALESCE(attempts.failed, false) DESC, s.position, l.position, l.id)
                                FILTER (WHERE p.id IS NULL))[1] AS next_id
                    FROM sections s JOIN lessons l ON l.section_id = s.id
                    LEFT JOIN learning_progress p ON p.enrollment_id = e.id AND p.lesson_id = l.id
                    LEFT JOIN LATERAL (
                        SELECT NOT BOOL_OR(a.passed) AS failed, MAX(a.submitted_at) AS last_attempt
                        FROM quizzes q JOIN quiz_attempts a ON q.id = a.quiz_id
                        WHERE q.lesson_id = l.id AND a.student_id = e.student_id AND a.submitted_at >= e.enrolled_at
                    ) attempts ON l.lesson_type = 'QUIZ'
                    WHERE s.course_id = e.course_id AND l.status = 'PUBLISHED'
                      AND l.lesson_type IN ('TEXT', 'VIDEO', 'QUIZ')
                ) lessons
                LEFT JOIN lessons next_lesson ON next_lesson.id = lessons.next_id
                CROSS JOIN LATERAL (
                    SELECT MAX(LEAST(a.occurred_at, a.created_at)) AS studied_at
                    FROM learning_activities a
                    JOIN lessons l ON l.id = a.lesson_id
                    JOIN sections s ON s.id = l.section_id AND s.course_id = e.course_id
                    WHERE a.student_id = e.student_id AND a.course_id = e.course_id
                      AND a.occurred_at >= e.enrolled_at AND a.occurred_at <= CURRENT_TIMESTAMP
                      AND ((a.activity_type = 'LESSON_VIEWED' AND l.lesson_type = 'TEXT'
                            AND a.metadata->>'reading_time_seconds' ~ '^[1-9][0-9]*$')
                        OR (a.activity_type = 'VIDEO_WATCHED' AND l.lesson_type = 'VIDEO'
                            AND a.metadata->>'duration_seconds' ~ '^[1-9][0-9]*$'))
                ) study
                CROSS JOIN LATERAL (
                    SELECT MAX(sub.submitted_at) AS submitted_at, AVG(sub.score / task.max_score) < 0.5 AS low_score
                    FROM assignment_submissions sub JOIN assignments task ON task.id = sub.assignment_id
                    WHERE task.course_id = e.course_id AND task.status = 'PUBLISHED'
                      AND sub.student_id = e.student_id AND sub.submitted_at >= e.enrolled_at
                ) tasks
                WHERE e.status = 'ACTIVE' AND e.student_id <> c.instructor_id
                  AND EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                              WHERE ur.user_id = e.student_id AND r.name = 'STUDENT')
                  __SCOPE__
            ), metrics AS (
                SELECT *, GREATEST(0, FLOOR(EXTRACT(EPOCH FROM
                    (CURRENT_TIMESTAMP - COALESCE(activity, enrolled_at))) / 86400)) AS days_inactive
                FROM evidence
            ), candidates AS (
                SELECT *, NOT certified AND next_id IS NOT NULL
                      AND (days_inactive >= 5 OR failed_quiz OR low_assignment) AS eligible
                FROM metrics
            )
            SELECT * FROM candidates
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public StudySupportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    public Optional<Evidence> suggestion(UUID student) {
        String sql = EVIDENCE.replace("__SCOPE__", "AND e.student_id = :student") + """
                WHERE NOT certified AND next_id IS NOT NULL
                ORDER BY (reminded_at IS NOT NULL AND (activity IS NULL OR activity <= reminded_at)) DESC,
                         reminded_at DESC NULLS LAST, failed_quiz DESC, days_inactive DESC, course_id LIMIT 1
                """;
        return named.query(sql, new MapSqlParameterSource("student", student), this::row).stream().findFirst();
    }

    public List<Evidence> roster(UUID instructor, UUID course) {
        String scope = "AND c.instructor_id = :instructor" + (course == null ? "" : " AND e.course_id = :course");
        String sql = EVIDENCE.replace("__SCOPE__", scope) + """
                WHERE eligible OR reminded_at > CURRENT_TIMESTAMP - INTERVAL '30 days'
                ORDER BY reminded_at DESC NULLS LAST, days_inactive DESC, student_id, course_id LIMIT 50
                """;
        return named.query(sql, new MapSqlParameterSource("instructor", instructor).addValue("course", course), this::row);
    }

    public Optional<Evidence> current(UUID instructor, UUID course, UUID student) {
        String sql = EVIDENCE.replace("__SCOPE__",
                "AND c.instructor_id = :instructor AND e.course_id = :course AND e.student_id = :student");
        return named.query(sql, new MapSqlParameterSource("instructor", instructor)
                .addValue("course", course).addValue("student", student), this::row).stream().findFirst();
    }

    // Serialize approvals on the existing enrollment even when no previous reminder exists.
    public boolean lockEnrollment(UUID instructor, UUID course, UUID student) {
        return !jdbc.queryForList("""
                SELECT e.id FROM enrollments e JOIN courses c ON c.id = e.course_id
                JOIN users u ON u.id = e.student_id
                WHERE e.course_id = ? AND e.student_id = ? AND c.instructor_id = ?
                  AND e.status = 'ACTIVE' AND c.status = 'PUBLISHED' AND u.status = 'ACTIVE'
                FOR UPDATE OF e FOR SHARE OF c, u
                """, UUID.class, course, student, instructor).isEmpty();
    }

    public Instant insert(UUID id, UUID instructor, Evidence row, String emailStatus) {
        return jdbc.queryForObject("""
                INSERT INTO study_reminders (id, instructor_id, student_id, course_id, lesson_id, email_status)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING reminded_at
                """, Timestamp.class, id, instructor, row.studentId(), row.courseId(), row.lessonId(), emailStatus).toInstant();
    }

    public boolean optedOut(UUID student) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM study_reminder_opt_outs WHERE student_id = ?)", Boolean.class, student));
    }

    public void setOptOut(UUID student, boolean optedOut) {
        if (optedOut) {
            jdbc.update("INSERT INTO study_reminder_opt_outs (student_id) VALUES (?) ON CONFLICT DO NOTHING", student);
            jdbc.update("UPDATE study_reminders SET email_status = 'UNAVAILABLE' WHERE student_id = ? AND email_status = 'QUEUED'", student);
        } else {
            jdbc.update("DELETE FROM study_reminder_opt_outs WHERE student_id = ?", student);
        }
    }

    private Evidence row(ResultSet rs, int index) throws SQLException {
        return new Evidence(rs.getObject("enrollment_id", UUID.class), rs.getObject("student_id", UUID.class),
                rs.getString("full_name"), rs.getString("email"), rs.getObject("course_id", UUID.class),
                rs.getString("title"), rs.getObject("next_id", UUID.class), rs.getString("next_title"),
                rs.getInt("total"), rs.getInt("completed"), rs.getTimestamp("enrolled_at").toInstant(),
                instant(rs, "activity"), rs.getInt("days_inactive"), rs.getBoolean("failed_quiz"),
                rs.getBoolean("low_assignment"), rs.getBoolean("eligible"), rs.getObject("reminder_id", UUID.class),
                instant(rs, "reminded_at"), rs.getString("email_status"), rs.getBoolean("opted_out"));
    }

    private Instant instant(ResultSet rs, String name) throws SQLException {
        Timestamp value = rs.getTimestamp(name);
        return value == null ? null : value.toInstant();
    }
}
