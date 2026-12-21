ALTER TABLE study_reminders
    ADD COLUMN reason varchar(24) NOT NULL DEFAULT 'INSTRUCTOR'
        CHECK (reason IN ('INSTRUCTOR','INACTIVE','ASSIGNMENT_DUE','QUIZ_DUE')),
    ADD COLUMN automatic_key text,
    ADD COLUMN assignment_id uuid REFERENCES assignments(id) ON DELETE CASCADE,
    ADD COLUMN scheduled_due_at timestamptz;

CREATE UNIQUE INDEX idx_study_reminders_automatic_key
    ON study_reminders(automatic_key) WHERE automatic_key IS NOT NULL;
CREATE INDEX idx_study_reminders_student_recent
    ON study_reminders(student_id, reminded_at DESC);
