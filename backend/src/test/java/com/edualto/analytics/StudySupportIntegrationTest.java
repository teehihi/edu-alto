package com.edualto.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edualto.AbstractIntegrationTest;
import com.edualto.analytics.dto.StudySupport;
import com.edualto.analytics.service.AutomaticStudyReminders;
import com.edualto.analytics.service.StudySupportService;
import com.edualto.auth.service.JwtTokenService;
import com.edualto.user.domain.RoleName;
import com.edualto.user.domain.User;
import com.edualto.user.repository.RoleRepository;
import com.edualto.user.repository.UserRepository;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

class StudySupportIntegrationTest extends AbstractIntegrationTest {
    private static final String LEARNER = "/api/v1/me/learning-analytics/early-support";
    private static final String ROSTER = "/api/v1/instructor/analytics/overview";
    private static final String INBOX = "/api/v1/me/realtime-notifications";

    @Autowired private MockMvc mvc;
    @Autowired private JwtTokenService jwt;
    @Autowired private RoleRepository roles;
    @Autowired private UserRepository users;
    @Autowired private JdbcTemplate db;
    @Autowired private ObjectMapper mapper;
    @Autowired private StudySupportService service;
    @Autowired private AutomaticStudyReminders automatic;
    @MockitoBean private JavaMailSender smtp;

    @DynamicPropertySource
    static void enableMockMail(DynamicPropertyRegistry registry) {
        registry.add("edualto.mail.enabled", () -> true);
        registry.add("edualto.mail.study-reminders-enabled", () -> true);
    }

    private final List<UUID> fixtures = new ArrayList<>();
    private final UUID course = UUID.randomUUID();
    private final UUID section = UUID.randomUUID();
    private final UUID lesson = UUID.randomUUID();
    private final UUID enrollment = UUID.randomUUID();
    private User teacher;
    private User learner;
    private String endpoint;

    private User account(RoleName name) {
        User user = new User("Test " + name, UUID.randomUUID() + "@example.test", "unused");
        user.addRole(roles.findByName(name).orElseThrow());
        user.activate();
        User saved = users.save(user);
        fixtures.add(saved.getId());
        return saved;
    }

    @BeforeEach
    void prepare() {
        teacher = account(RoleName.INSTRUCTOR);
        learner = account(RoleName.STUDENT);
        endpoint = "/api/v1/instructor/analytics/courses/" + course + "/students/" + learner.getId() + "/early-support";
        db.update("""
                INSERT INTO courses (id, instructor_id, title, slug, description, status, updated_at, published_at)
                VALUES (?, ?, 'Vật lý', ?, 'Khóa học mẫu', 'PUBLISHED', now(), now())
                """, course, teacher.getId(), "test-" + course);
        db.update("INSERT INTO sections (id, course_id, title, position, updated_at) VALUES (?, ?, 'Chương 1', 1, now())",
                section, course);
        db.update("""
                INSERT INTO lessons (id, section_id, title, content, position, status, updated_at)
                VALUES (?, ?, 'Bản nháp', 'Ẩn', 1, 'DRAFT', now()),
                       (?, ?, 'Vận tốc', 'Bài học', 2, 'PUBLISHED', now()),
                       (?, ?, 'Gia tốc', 'Bài tiếp theo', 3, 'PUBLISHED', now())
                """, UUID.randomUUID(), section, lesson, section, UUID.randomUUID(), section);
        db.update("""
                INSERT INTO enrollments (id, student_id, course_id, enrolled_at)
                VALUES (?, ?, ?, now() - interval '10 days')
                """, enrollment, learner.getId(), course);
    }

    @AfterEach
    void cleanup() {
        db.update("DELETE FROM assignment_submissions WHERE assignment_id IN (SELECT id FROM assignments WHERE course_id=?)", course);
        db.update("DELETE FROM enrollments WHERE course_id = ?", course);
        db.update("DELETE FROM courses WHERE id = ?", course);
        users.deleteAllById(fixtures);
    }

    private String auth(User user) {
        return "Bearer " + jwt.createAccessToken(user);
    }

    private String preview() throws Exception {
        String result = mvc.perform(get(endpoint).header("Authorization", auth(teacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.lessonTitle").value("Vận tốc"))
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(result).get("data").get("previewId").asString();
    }

    private ResultActions approve(User user, String previewId) throws Exception {
        return mvc.perform(post(endpoint).header("Authorization", auth(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"approved\":true,\"previewId\":\"" + previewId + "\"}"));
    }

    private void optOut() throws Exception {
        mvc.perform(put(LEARNER + "/email-preference").header("Authorization", auth(learner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"emailOptOut\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.emailOptOut").value(true));
    }

    @Test
    void previewApprovalOptOutAndReturnRequireActualStudy() throws Exception {
        optOut();
        String link = "/learning/lessons/" + lesson + "?courseId=" + course;
        mvc.perform(get(LEARNER).header("Authorization", auth(learner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestion.actionHref").value(link))
                .andExpect(jsonPath("$.data.suggestion.totalLessons").value(2))
                .andExpect(jsonPath("$.data.suggestion.hasActivity").value(false))
                .andExpect(jsonPath("$.data.suggestion.daysInactive").value(10));
        String id = preview();
        assertThat(countNotifications()).isZero();
        mvc.perform(post(endpoint).header("Authorization", auth(teacher)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"approved\":false,\"previewId\":\"" + id + "\"}")).andExpect(status().isBadRequest());
        approve(teacher, id).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REMINDED"))
                .andExpect(jsonPath("$.data.emailStatus").value("UNAVAILABLE"));
        mvc.perform(get(INBOX).header("Authorization", auth(learner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].linkUrl").value(link));
        db.update("""
                INSERT INTO learning_activities (id, student_id, course_id, lesson_id, activity_type)
                VALUES (?, ?, ?, ?, 'LESSON_VIEWED'), (?, ?, ?, ?, 'ASSIGNMENT_GRADED')
                """, UUID.randomUUID(), learner.getId(), course, lesson, UUID.randomUUID(), learner.getId(), course, lesson);
        expectRoster("REMINDED");
        mvc.perform(post("/api/v1/lessons/{lessonId}/complete", lesson)
                .header("Authorization", auth(learner))).andExpect(status().isOk());
        expectRoster("RETURNED");
        mvc.perform(get(LEARNER).header("Authorization", auth(learner)))
                .andExpect(jsonPath("$.data.suggestion.completedLessons").value(1))
                .andExpect(jsonPath("$.data.suggestion.lessonTitle").value("Gia tốc"));
        verifyNoInteractions(smtp);
    }

    private void expectRoster(String statusName) throws Exception {
        mvc.perform(get(ROSTER).param("courseId", course.toString()).header("Authorization", auth(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.atRiskStudents[0].support.status").value(statusName))
                .andExpect(jsonPath("$.data.atRiskStudents[0].support.canSend").value(false))
                .andExpect(jsonPath("$.data.atRiskStudents[0].completionProbabilityPct").doesNotExist());
    }

    @Test
    void enforcesOwnershipStudentIdentityEnrollmentAndPublicationAtSendTime() throws Exception {
        String id = preview();
        User outsider = account(RoleName.INSTRUCTOR);
        User unrelated = account(RoleName.STUDENT);
        mvc.perform(get(LEARNER).header("Authorization", auth(unrelated)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.suggestion").doesNotExist());
        mvc.perform(get(endpoint).header("Authorization", auth(outsider))).andExpect(status().isNotFound());
        approve(outsider, id).andExpect(status().isNotFound());
        approve(learner, id).andExpect(status().isForbidden());
        mvc.perform(get(endpoint.replace(learner.getId().toString(), unrelated.getId().toString()))
                .header("Authorization", auth(teacher))).andExpect(status().isNotFound());
        db.update("UPDATE courses SET status = 'ARCHIVED' WHERE id = ?", course);
        approve(teacher, id).andExpect(status().isNotFound());
        db.update("UPDATE courses SET status = 'PUBLISHED' WHERE id = ?", course);
        db.update("DELETE FROM enrollments WHERE id = ?", enrollment);
        approve(teacher, id).andExpect(status().isNotFound());
        assertThat(countNotifications()).isZero();
        verifyNoInteractions(smtp);
    }

    @Test
    void concurrentApprovalsAreIdempotentAndSevenDayCooldownIsEnforced() throws Exception {
        optOut();
        UUID id = UUID.fromString(preview());
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var calls = new ArrayList<Future<StudySupport.Status>>();
            for (int i = 0; i < 2; i++) {
                calls.add(executor.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return service.approve(teacher.getId(), course, learner.getId(), new StudySupport.Approval(true, id));
                }));
            }
            start.countDown();
            for (var call : calls) assertThat(call.get(15, TimeUnit.SECONDS).status()).isEqualTo("REMINDED");
        }
        assertThat(countNotifications()).isOne();
        approve(teacher, preview()).andExpect(status().isConflict());
        db.update("UPDATE study_reminders SET reminded_at = now() - interval '7 days' WHERE id = ?", id);
        approve(teacher, preview()).andExpect(status().isOk());
        assertThat(countNotifications()).isEqualTo(2);
        approve(teacher, id.toString()).andExpect(status().isConflict());
        verifyNoInteractions(smtp);
    }

    @Test
    void failedMailNeverRemovesTheAppNotificationOrReportsEmailSuccess() throws Exception {
        MimeMessage email = new MimeMessage(Session.getInstance(new Properties()));
        when(smtp.createMimeMessage()).thenReturn(email);
        doThrow(new MailSendException("simulated outage")).when(smtp).send(any(MimeMessage.class));
        String id = preview();
        approve(teacher, id).andExpect(status().isOk()).andExpect(jsonPath("$.data.emailStatus").value("QUEUED"));
        await().atMost(Duration.ofSeconds(10)).until(() -> delivery(id).equals("FAILED"));
        approve(teacher, id).andExpect(status().isOk()).andExpect(jsonPath("$.data.emailStatus").value("FAILED"));
        assertThat(countNotifications()).isOne();
        verify(smtp).send(email);
    }

    @Test
    void onlyTheApprovedStudentGetsTheNeutralMessageAndOptOutLink() throws Exception {
        MimeMessage email = new MimeMessage(Session.getInstance(new Properties()));
        when(smtp.createMimeMessage()).thenReturn(email);
        String id = preview();
        approve(teacher, id).andExpect(status().isOk()).andExpect(jsonPath("$.data.emailStatus").value("QUEUED"));
        await().atMost(Duration.ofSeconds(10)).until(() -> delivery(id).equals("SENT"));
        verify(smtp).send(email);
        assertThat(email.getRecipients(Message.RecipientType.TO)).hasSize(1);
        assertThat(email.getAllRecipients()[0].toString()).isEqualTo(learner.getEmail());
        assertThat(email.getContent().toString()).contains("/learning/lessons/" + lesson, "/learning#early-support-email")
                .doesNotContain("điểm", "nguy cơ", "chưa đạt", "nghỉ", "10 ngày", "%");
    }

    @Test
    void automaticDeadlineTakesPriorityAndOptOutStillReceivesOnlyAnInAppReminder() throws Exception {
        optOut();
        UUID assignment = UUID.randomUUID();
        db.update("""
                INSERT INTO assignments(id,course_id,instructor_id,title,description,due_at,max_score,status)
                VALUES (?,?,?,'Bài tập thử','Nộp trước hạn',now()+interval '18 hours',10,'PUBLISHED')
                """, assignment, course, teacher.getId());

        automatic.scan();
        automatic.scan();

        assertThat(countNotifications()).isOne();
        assertThat(latestReason()).isEqualTo("ASSIGNMENT_DUE");
        mvc.perform(get(INBOX).header("Authorization", auth(learner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].linkUrl").value("/learning/assignments"));
        verifyNoInteractions(smtp);
    }

    @Test
    void scheduledQuizUsesExplicitDeadlineAndLinksToTheCorrectLesson() throws Exception {
        optOut();
        insertQuizWithDeadline();
        automatic.scan();
        automatic.scan();
        assertThat(countNotifications()).isOne();
        assertThat(latestReason()).isEqualTo("QUIZ_DUE");
        mvc.perform(get(INBOX).header("Authorization", auth(learner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].linkUrl").value(
                        "/learning/lessons/" + lesson + "?courseId=" + course));
        verifyNoInteractions(smtp);
    }

    @Test
    void longInactivityNotifiesOnceWithoutAskingForAnEmailOptIn() throws Exception {
        MimeMessage email = new MimeMessage(Session.getInstance(new Properties()));
        when(smtp.createMimeMessage()).thenReturn(email);
        automatic.scan();
        await().atMost(Duration.ofSeconds(10)).until(() -> "SENT".equals(db.queryForObject(
                "SELECT email_status FROM study_reminders WHERE student_id=?", String.class, learner.getId())));
        automatic.scan();
        assertThat(countNotifications()).isOne();
        assertThat(latestReason()).isEqualTo("INACTIVE");
        assertThat(email.getAllRecipients()[0].toString()).isEqualTo(learner.getEmail());
        assertThat(email.getSubject()).isEqualTo("Tiếp tục bài học của bạn");
    }

    @Test
    void newlyActiveStudentDoesNotReceiveReminderForAnAlreadySubmittedAssignment() throws Exception {
        optOut();
        UUID assignment = UUID.randomUUID();
        db.update("""
                INSERT INTO assignments(id,course_id,instructor_id,title,description,due_at,max_score,status)
                VALUES (?,?,?,'Bài tập thử','Nộp trước hạn',now()+interval '18 hours',10,'PUBLISHED')
                """, assignment, course, teacher.getId());
        db.update("""
                INSERT INTO assignment_submissions(id,assignment_id,student_id,response_text)
                VALUES (?,?,?,'Đã làm')
                """, UUID.randomUUID(), assignment, learner.getId());
        automatic.scan();
        assertThat(countNotifications()).isZero();
        db.update("DELETE FROM assignment_submissions WHERE assignment_id=?", assignment);
        verifyNoInteractions(smtp);
    }

    private void insertQuizWithDeadline() {
        db.update("UPDATE lessons SET lesson_type='QUIZ' WHERE id=?", lesson);
        db.update("""
                INSERT INTO quizzes(id,lesson_id,passing_score,questions_per_attempt,duration_minutes,due_at)
                VALUES (?,?,60,1,10,now()+interval '18 hours')
                """, UUID.randomUUID(), lesson);
    }

    private String latestReason() {
        return db.queryForObject("SELECT reason FROM study_reminders WHERE student_id=? ORDER BY reminded_at DESC LIMIT 1",
                String.class, learner.getId());
    }

    private String delivery(String id) {
        return db.queryForObject("SELECT email_status FROM study_reminders WHERE id = ?", String.class, UUID.fromString(id));
    }

    private int countNotifications() {
        return db.queryForObject("SELECT COUNT(*) FROM notifications WHERE recipient_id = ?", Integer.class, learner.getId());
    }
}
