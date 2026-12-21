-- This optional calendar deadline is separate from the attempt time limit.
ALTER TABLE quizzes ADD COLUMN due_at TIMESTAMPTZ;

CREATE INDEX idx_quizzes_due_at ON quizzes (due_at) WHERE due_at IS NOT NULL;
