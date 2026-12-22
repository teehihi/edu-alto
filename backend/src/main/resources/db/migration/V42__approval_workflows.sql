alter table users drop constraint chk_users_status;
alter table users add constraint chk_users_status check (status in ('PENDING_VERIFICATION', 'PENDING_APPROVAL', 'REJECTED', 'ACTIVE', 'LOCKED', 'DISABLED'));
alter table courses drop constraint chk_courses_status;
alter table courses add constraint chk_courses_status check (status in ('DRAFT', 'PENDING_APPROVAL', 'REJECTED', 'PUBLISHED', 'ARCHIVED'));

-- Lock reviewed content while a course is awaiting a decision. The row lock also
-- serializes edits with an administrator's approval transaction.
create or replace function guard_pending_course_content() returns trigger language plpgsql as $$
declare target_course uuid; current_status varchar(40);
begin
    if tg_table_name in ('sections', 'course_subtitle_languages') then
        target_course := coalesce(new.course_id, old.course_id);
    elsif tg_table_name = 'assignments' then
        target_course := coalesce(new.course_id, old.course_id);
    elsif tg_table_name = 'lessons' then
        select course_id into target_course from sections where id = coalesce(new.section_id, old.section_id);
    elsif tg_table_name in ('lesson_attachments', 'lesson_objectives', 'quizzes') then
        select s.course_id into target_course from lessons l join sections s on s.id = l.section_id
          where l.id = coalesce(new.lesson_id, old.lesson_id);
    elsif tg_table_name = 'quiz_questions' then
        select s.course_id into target_course from quizzes q join lessons l on l.id=q.lesson_id
          join sections s on s.id=l.section_id where q.id=coalesce(new.quiz_id, old.quiz_id);
    elsif tg_table_name = 'quiz_options' then
        select s.course_id into target_course from quiz_questions qq join quizzes q on q.id=qq.quiz_id
          join lessons l on l.id=q.lesson_id join sections s on s.id=l.section_id
          where qq.id=coalesce(new.question_id, old.question_id);
    end if;
    if target_course is not null then
        select status into current_status from courses where id=target_course for update;
        if current_status = 'PENDING_APPROVAL' then
            raise exception 'COURSE_PENDING_APPROVAL_LOCK' using errcode='check_violation';
        end if;
    end if;
    if tg_op = 'DELETE' then return old; end if;
    return new;
end $$;

create trigger guard_pending_sections before insert or update or delete on sections for each row execute function guard_pending_course_content();
create trigger guard_pending_lessons before insert or update or delete on lessons for each row execute function guard_pending_course_content();
create trigger guard_pending_assignments before insert or update or delete on assignments for each row execute function guard_pending_course_content();
create trigger guard_pending_attachments before insert or update or delete on lesson_attachments for each row execute function guard_pending_course_content();
create trigger guard_pending_objectives before insert or update or delete on lesson_objectives for each row execute function guard_pending_course_content();
create trigger guard_pending_quizzes before insert or update or delete on quizzes for each row execute function guard_pending_course_content();
create trigger guard_pending_questions before insert or update or delete on quiz_questions for each row execute function guard_pending_course_content();
create trigger guard_pending_options before insert or update or delete on quiz_options for each row execute function guard_pending_course_content();

create trigger guard_pending_subtitle_languages before insert or update or delete on course_subtitle_languages for each row execute function guard_pending_course_content();
