-- An opt-out applies to study reminders only. It never changes security or in-app notifications.
CREATE TABLE study_reminder_opt_outs (
    student_id uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE
);

-- Each row represents a single instructor approval and, when eligible, its email outbox item.
CREATE TABLE study_reminders (
    id uuid PRIMARY KEY,
    student_id uuid NOT NULL,
    course_id uuid NOT NULL,
    instructor_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    lesson_id uuid REFERENCES lessons(id) ON DELETE SET NULL,
    reminded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    email_status varchar(16) NOT NULL CHECK (email_status IN ('UNAVAILABLE','QUEUED','SENDING','SENT','FAILED')),
    claimed_at timestamptz,
    FOREIGN KEY (student_id, course_id) REFERENCES enrollments(student_id, course_id) ON DELETE CASCADE
);

CREATE INDEX idx_study_reminders_latest ON study_reminders(student_id, course_id, reminded_at DESC);
CREATE INDEX idx_study_reminders_pending ON study_reminders(reminded_at)
    WHERE email_status IN ('QUEUED', 'SENDING');

INSERT INTO permissions (name, api_path, method, module, description)
VALUES ('APPROVE_STUDY_REMINDER', '/api/v1/instructor/analytics/courses/*/students/*/early-support',
        'POST', 'INSTRUCTOR', 'Duyệt lời nhắc học cho học viên của khóa học');

INSERT INTO roles_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.name = 'INSTRUCTOR' AND p.name = 'APPROVE_STUDY_REMINDER';
