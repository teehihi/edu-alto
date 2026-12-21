package com.edualto.learning;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edualto.AbstractIntegrationTest;
import com.edualto.auth.service.JwtTokenService;
import com.edualto.course.domain.Course;
import com.edualto.course.domain.CourseLevel;
import com.edualto.course.domain.CourseStatus;
import com.edualto.course.domain.Lesson;
import com.edualto.course.domain.LessonStatus;
import com.edualto.course.domain.LessonType;
import com.edualto.course.domain.Section;
import com.edualto.course.repository.CourseRepository;
import com.edualto.course.repository.LessonRepository;
import com.edualto.course.repository.SectionRepository;
import com.edualto.user.domain.Role;
import com.edualto.user.domain.RoleName;
import com.edualto.user.domain.User;
import com.edualto.user.repository.RoleRepository;
import com.edualto.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

class VideoCheckpointIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private JwtTokenService jwtTokens;

    @Autowired
    private UserRepository users;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private CourseRepository courses;

    @Autowired
    private SectionRepository sections;

    @Autowired
    private LessonRepository lessons;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> userIds = new ArrayList<>();
    private final List<UUID> courseIds = new ArrayList<>();

    @AfterEach
    void cleanFixtures() {
        for (UUID courseId : courseIds) {
            jdbc.update("delete from learning_progress where course_id = ?", courseId);
            jdbc.update("delete from enrollments where course_id = ?", courseId);
        }
        courses.deleteAllById(courseIds);
        users.deleteAllById(userIds);
        courseIds.clear();
        userIds.clear();
    }

    @Test
    void checkpointConfigurationEnforcesOwnershipOrderingPrivacyAndReload() throws Exception {
        User instructor = createUser(RoleName.INSTRUCTOR);
        User otherInstructor = createUser(RoleName.INSTRUCTOR);
        User student = createUser(RoleName.STUDENT);
        User outsider = createUser(RoleName.STUDENT);
        Course course = createCourse(instructor);
        Section section = sections.save(new Section(UUID.randomUUID(), course.getId(), "Chương 1", null, 1));
        Lesson lesson = lessons.save(new Lesson(UUID.randomUUID(), section.getId(), "Video 1", null, null,
                null, LessonType.VIDEO, 1, 60, false, "video/test.mp4", LessonStatus.PUBLISHED));

        String instructorToken = token(instructor);
        String otherInstructorToken = token(otherInstructor);
        String studentToken = token(student);
        String outsiderToken = token(outsider);
        enroll(studentToken, course.getId());

        putCheckpoints(otherInstructorToken, course, lesson, """
                {"checkpoints":[]}
                """).andExpect(status().isForbidden());

        putCheckpoints(instructorToken, course, lesson, """
                {"checkpoints":[
                  {"atSecond":10,"prompt":"Câu 1","options":["A","B"],"correctIndex":0},
                  {"atSecond":20,"prompt":"Câu 2","options":["C","D"],"correctIndex":1}
                ]}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(2)));

        mockMvc.perform(get("/api/v1/lessons/{lessonId}/video-checkpoints", lesson.getId())
                        .header("Authorization", "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/lessons/{lessonId}/video-checkpoints", lesson.getId())
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].correctIndex").doesNotExist())
                .andExpect(jsonPath("$.data[0].answered").value(false));

        mockMvc.perform(post("/api/v1/lessons/{lessonId}/complete", lesson.getId())
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VIDEO_CHECKPOINTS_REQUIRED"));

        answer(studentToken, lesson, 0, 3).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_CHECKPOINT_OPTION"));
        answer(studentToken, lesson, 1, 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VIDEO_CHECKPOINT_ORDER_REQUIRED"));
        answer(studentToken, lesson, 0, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answeredCorrect").value(false));
        answer(studentToken, lesson, 1, 1).andExpect(status().isConflict());
        answer(studentToken, lesson, 0, 0).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answeredCorrect").value(true));
        answer(studentToken, lesson, 0, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answeredCorrect").value(true));
        answer(studentToken, lesson, 1, 1).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answeredCorrect").value(true));

        putCheckpoints(instructorToken, course, lesson, """
                {"checkpoints":[
                  {"atSecond":10,"prompt":"Câu 1","options":["A","B"],"correctIndex":0},
                  {"atSecond":20,"prompt":"Câu 2","options":["C","D"],"correctIndex":1}
                ]}
                """).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/lessons/{lessonId}/video-checkpoints", lesson.getId())
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].answeredCorrect").value(true))
                .andExpect(jsonPath("$.data[1].answeredCorrect").value(true));
        mockMvc.perform(post("/api/v1/lessons/{lessonId}/complete", lesson.getId())
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk());
    }

    @Test
    void checkpointConfigurationRejectsNullItemsDuplicateTimesAndImpossibleOptions() throws Exception {
        User instructor = createUser(RoleName.INSTRUCTOR);
        Course course = createCourse(instructor);
        Section section = sections.save(new Section(UUID.randomUUID(), course.getId(), "Chương 1", null, 1));
        Lesson lesson = lessons.save(new Lesson(UUID.randomUUID(), section.getId(), "Video 1", null, null,
                null, LessonType.VIDEO, 1, 60, false, "video/test.mp4", LessonStatus.PUBLISHED));
        String token = token(instructor);

        putCheckpoints(token, course, lesson, """
                {"checkpoints":[{"atSecond":10,"prompt":"A","options":["A"," a "],"correctIndex":0}]}
                """).andExpect(status().isBadRequest());
        putCheckpoints(token, course, lesson, "{\"checkpoints\":[null]}")
                .andExpect(status().isBadRequest());
        putCheckpoints(token, course, lesson, """
                {"checkpoints":[
                  {"atSecond":20,"prompt":"A","options":["1","2"],"correctIndex":0},
                  {"atSecond":20,"prompt":"B","options":["1","2"],"correctIndex":0}
                ]}
                """).andExpect(status().isBadRequest());
        putCheckpoints(token, course, lesson, """
                {"checkpoints":[{"atSecond":60,"prompt":"A","options":["1","2"],"correctIndex":0}]}
                """).andExpect(status().isBadRequest());
        putCheckpoints(token, course, lesson, """
                {"checkpoints":[{"atSecond":10,"prompt":"A","options":["1"],"correctIndex":0}]}
                """).andExpect(status().isBadRequest());
    }

    private ResultActions putCheckpoints(
            String token, Course course, Lesson lesson, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/instructor/courses/{courseId}/lessons/{lessonId}/video-checkpoints",
                        course.getId(), lesson.getId())
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(body));
    }

    private ResultActions answer(
            String token, Lesson lesson, int checkpointPosition, int selectedIndex) throws Exception {
        List<UUID> checkpointIds = jdbc.query("""
                select id from video_checkpoints where lesson_id = ? order by at_second
                """, (rs, row) -> rs.getObject(1, UUID.class), lesson.getId());
        return mockMvc.perform(post("/api/v1/lessons/{lessonId}/video-checkpoints/{checkpointId}/answer",
                        lesson.getId(), checkpointIds.get(checkpointPosition))
                .header("Authorization", "Bearer " + token)
                .contentType("application/json")
                .content(mapper.writeValueAsString(Map.of("selectedIndex", selectedIndex))));
    }

    private void enroll(String token, UUID courseId) throws Exception {
        mockMvc.perform(post("/api/v1/courses/{courseId}/enrollments", courseId)
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private User createUser(RoleName roleName) {
        Role role = roles.findByName(roleName)
                .orElseGet(() -> roles.save(new Role(roleName, "Checkpoint integration test role")));
        String suffix = UUID.randomUUID().toString();
        User user = new User("Checkpoint " + roleName, suffix + "@edualto.test", "not-a-real-password-hash");
        user.addRole(role);
        user.activate();
        User saved = users.save(user);
        userIds.add(saved.getId());
        return saved;
    }

    private Course createCourse(User instructor) {
        String suffix = UUID.randomUUID().toString();
        Course course = new Course(UUID.randomUUID(), instructor.getId(), "Checkpoint course",
                "checkpoint-" + suffix, null, "Course", BigDecimal.ZERO, null,
                CourseLevel.ALL_LEVELS, "vi", null);
        course.setStatus(CourseStatus.PUBLISHED);
        course.setPublishedAt(Instant.now());
        Course saved = courses.save(course);
        courseIds.add(saved.getId());
        return saved;
    }

    private String token(User user) {
        return jwtTokens.createAccessToken(user);
    }
}
