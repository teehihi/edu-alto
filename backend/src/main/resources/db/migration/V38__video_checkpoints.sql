create table video_checkpoints (
    id uuid primary key,
    lesson_id uuid not null references lessons(id) on delete cascade,
    at_second integer not null,
    prompt varchar(500) not null,
    options jsonb not null,
    correct_index integer not null,
    created_at timestamptz not null default current_timestamp,
    constraint chk_video_checkpoint_second check (at_second between 1 and 86400),
    constraint chk_video_checkpoint_options check (jsonb_typeof(options) = 'array' and jsonb_array_length(options) between 2 and 6),
    constraint chk_video_checkpoint_correct_index check (correct_index >= 0 and correct_index < jsonb_array_length(options)),
    constraint uq_video_checkpoint_lesson_second unique (lesson_id, at_second)
);

create table video_checkpoint_answers (
    id uuid primary key,
    checkpoint_id uuid not null references video_checkpoints(id) on delete cascade,
    user_id uuid not null references users(id) on delete cascade,
    selected_index integer not null,
    correct boolean not null,
    answered_at timestamptz not null default current_timestamp,
    constraint uq_video_checkpoint_answer unique (checkpoint_id, user_id),
    constraint chk_video_checkpoint_selected_index check (selected_index >= 0)
);

create index idx_video_checkpoint_answers_user on video_checkpoint_answers(user_id, checkpoint_id);
