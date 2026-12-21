package com.edualto.learning.repository;

import com.edualto.learning.dto.VideoCheckpointRequest;
import com.edualto.learning.dto.VideoCheckpointResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
public class VideoCheckpointRepository {
    private static final TypeReference<List<String>> OPTIONS = new TypeReference<>() {};
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public VideoCheckpointRepository(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public record VideoLesson(UUID instructorId, int durationSeconds) {}

    // A replacement is exclusive. Concurrent learners only take shared locks, held until the
    // answer or completion commits. This also serializes edits with lesson deletion.
    public VideoLesson findVideo(UUID courseId, UUID lessonId, boolean editing, boolean grading) {
        String lock = editing ? " for update of l" : grading ? " for share of l" : "";
        return jdbc.query("""
                select c.instructor_id, l.duration_seconds
                from lessons l
                join sections s on s.id = l.section_id
                join courses c on c.id = s.course_id
                where l.id = ? and c.id = ? and l.lesson_type = 'VIDEO'
                """ + lock, rs -> rs.next()
                ? new VideoLesson(rs.getObject("instructor_id", UUID.class), rs.getInt("duration_seconds"))
                : null, lessonId, courseId);
    }

    public List<VideoCheckpointResponse> questions(UUID lessonId) {
        return jdbc.query("""
                select id, at_second, prompt, options, correct_index
                from video_checkpoints where lesson_id = ? order by at_second
                """, this::question, lessonId);
    }

    public VideoCheckpointResponse findQuestion(UUID lessonId, UUID checkpointId) {
        return jdbc.query("""
                select id, at_second, prompt, options, correct_index
                from video_checkpoints where lesson_id = ? and id = ?
                """, rs -> rs.next() ? question(rs, 0) : null, lessonId, checkpointId);
    }

    private VideoCheckpointResponse question(ResultSet rs, int row) throws SQLException {
        return new VideoCheckpointResponse(rs.getObject("id", UUID.class), rs.getInt("at_second"),
                rs.getString("prompt"), mapper.readValue(rs.getString("options"), OPTIONS),
                rs.getInt("correct_index"), false, false);
    }

    public List<VideoCheckpointResponse> forStudent(UUID lessonId, UUID studentId) {
        return jdbc.query("""
                select q.id, q.at_second, q.prompt, q.options, a.id as answer_id, a.correct
                from video_checkpoints q
                left join video_checkpoint_answers a on a.checkpoint_id = q.id and a.user_id = ?
                where q.lesson_id = ? order by q.at_second
                """, (rs, row) -> new VideoCheckpointResponse(rs.getObject("id", UUID.class),
                rs.getInt("at_second"), rs.getString("prompt"), mapper.readValue(rs.getString("options"), OPTIONS),
                null, rs.getObject("answer_id") != null, rs.getBoolean("correct")), studentId, lessonId);
    }

    public void add(UUID lessonId, VideoCheckpointRequest question) {
        jdbc.update("""
                insert into video_checkpoints (id, lesson_id, at_second, prompt, options, correct_index)
                values (?, ?, ?, ?, cast(? as jsonb), ?)
                """, UUID.randomUUID(), lessonId, question.atSecond(), question.prompt(),
                mapper.writeValueAsString(question.options()), question.correctIndex());
    }

    public void remove(UUID checkpointId) {
        jdbc.update("delete from video_checkpoints where id = ?", checkpointId);
    }

    public boolean hasUnansweredBefore(UUID lessonId, UUID studentId, int second) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (
                    select 1 from video_checkpoints q
                    where q.lesson_id = ? and q.at_second < ?
                      and not exists (select 1 from video_checkpoint_answers a
                                      where a.checkpoint_id = q.id and a.user_id = ? and a.correct)
                )
                """, Boolean.class, lessonId, second, studentId));
    }

    public boolean saveAnswer(UUID checkpointId, UUID studentId, int selectedIndex, boolean correct) {
        // A stale tab cannot undo an answer already accepted for the same question revision.
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                insert into video_checkpoint_answers as a
                    (id, checkpoint_id, user_id, selected_index, correct)
                values (?, ?, ?, ?, ?)
                on conflict (checkpoint_id, user_id) do update set
                    selected_index = case when a.correct then a.selected_index else excluded.selected_index end,
                    correct = a.correct or excluded.correct,
                    answered_at = case when a.correct then a.answered_at else current_timestamp end
                returning correct
                """, Boolean.class, UUID.randomUUID(), checkpointId, studentId, selectedIndex, correct));
    }
}
