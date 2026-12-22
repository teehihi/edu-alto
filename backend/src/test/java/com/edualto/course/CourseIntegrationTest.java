package com.edualto.course;

import com.edualto.auth.domain.EmailOtp;
import com.edualto.auth.domain.OtpPurpose;
import com.edualto.auth.repository.EmailOtpRepository;
import com.edualto.auth.repository.RefreshTokenRepository;
import com.edualto.admin.service.ApprovalService;
import com.edualto.course.domain.Section;
import com.edualto.user.domain.Role;
import com.edualto.user.domain.RoleName;
import com.edualto.user.repository.RoleRepository;
import com.edualto.course.domain.CourseLevel;
import com.edualto.course.domain.CourseStatus;
import com.edualto.course.domain.Lesson;
import com.edualto.course.domain.LessonStatus;
import com.edualto.course.domain.LessonType;
import com.edualto.course.repository.CourseRepository;
import com.edualto.course.repository.SectionRepository;
import com.edualto.course.repository.LessonRepository;
import com.edualto.profile.domain.Profile;
import com.edualto.profile.repository.InstructorProfileRepository;
import com.edualto.profile.repository.ProfileRepository;
import com.edualto.profile.repository.StudentProfileRepository;
import com.edualto.storage.service.StorageService;
import com.edualto.user.domain.User;
import com.edualto.user.repository.UserRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import com.edualto.AbstractIntegrationTest;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CourseIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProfileRepository profileRepository;

    @Autowired
    private StudentProfileRepository studentProfileRepository;

    @Autowired
    private InstructorProfileRepository instructorProfileRepository;

    @Autowired
    private EmailOtpRepository emailOtpRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private LessonRepository lessonRepository;

    @Autowired
    private ApprovalService approvalService;

    @Autowired
    private RoleRepository roleRepository;

    @MockitoBean
    private StorageService storageService;

    @BeforeEach
    void setUp() {
        courseRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        emailOtpRepository.deleteAll();
        studentProfileRepository.deleteAll();
        instructorProfileRepository.deleteAll();
        profileRepository.deleteAll();
        userRepository.deleteAll();
    }

    private ResultActions postJson(String uri, Object body) throws Exception {
        return mockMvc.perform(post(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions postJsonAuth(String uri, Object body, String token) throws Exception {
        return mockMvc.perform(post(uri)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions putJsonAuth(String uri, Object body, String token) throws Exception {
        return mockMvc.perform(put(uri)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private String registerAndLogin(String fullName, String email, String password, String role, String learningGoal, String expertise, String bio) throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("fullName", fullName);
        req.put("email", email);
        req.put("password", password);
        req.put("confirmPassword", password);
        req.put("role", role);
        if (learningGoal != null) req.put("learningGoal", learningGoal);
        if (expertise != null) req.put("expertise", expertise);
        if (bio != null) req.put("bio", bio);

        postJson("/api/v1/auth/register", req).andExpect(status().isOk());

        User user = userRepository.findByEmail(email).orElseThrow();
        EmailOtp otp = emailOtpRepository.findAll().stream()
                .filter(item -> item.getUser().getId().equals(user.getId()) && item.getPurpose() == OtpPurpose.EMAIL_VERIFICATION)
                .findFirst()
                .orElseThrow();

        postJson("/api/v1/auth/verify-email", Map.of("email", email, "otp", "123456"))
                .andExpect(status().isOk());

        if ("INSTRUCTOR".equals(role)) {
            User approved = userRepository.findByEmail(email).orElseThrow();
            approved.activate();
            userRepository.save(approved);
        }

        String response = postJson("/api/v1/auth/login", Map.of("email", email, "password", password))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode root = objectMapper.readTree(response);
        return root.get("data").get("accessToken").asText();
    }

    @Test
    void courseMustBeSubmittedAndReviewedBeforePublication() throws Exception {
        String token = registerAndLogin("Giảng viên", "review@example.com", "Pass123456", "INSTRUCTOR", null, "Lập trình", null);
        String response = postJsonAuth("/api/v1/instructor/courses", Map.of("title", "Khóa học duyệt", "description", "Mô tả khóa học"), token)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        UUID courseId = UUID.fromString(objectMapper.readTree(response).get("data").get("id").asText());
        postJsonAuth("/api/v1/instructor/courses/" + courseId + "/publish", Map.of(), token)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("COURSE_CURRICULUM_REQUIRED"));
        UUID sectionId = UUID.randomUUID();
        sectionRepository.save(new Section(sectionId, courseId, "Chương 1", "Giới thiệu", 1));
        lessonRepository.save(new Lesson(UUID.randomUUID(), sectionId, "Bài 1", "bai-1", null, "Nội dung", LessonType.TEXT, 1, 60, false, null, LessonStatus.DRAFT));
        postJsonAuth("/api/v1/instructor/courses/" + courseId + "/publish", Map.of(), token)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"));
        putJsonAuth("/api/v1/instructor/courses/" + courseId, Map.of("title", "Thay đổi", "description", "Mô tả"), token)
                .andExpect(status().isConflict());
        putJsonAuth("/api/v1/instructor/courses/" + courseId + "/sections/" + sectionId,
                Map.of("title", "Chương thay đổi", "description", "Mô tả"), token)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("COURSE_PENDING_APPROVAL"));
        Role adminRole = roleRepository.findByName(RoleName.ADMIN).orElseGet(() -> roleRepository.save(new Role(RoleName.ADMIN, "Admin")));
        User admin = new User("Admin", "review-admin@example.com", "hash");
        admin.addRole(adminRole);
        admin.activate();
        userRepository.save(admin);
        approvalService.reviewCourse(admin.getId(), courseId, true);
        assertThat(courseRepository.findById(courseId).orElseThrow().getStatus()).isEqualTo(CourseStatus.PUBLISHED);
    }

    @Test
    void instructorCourseFullLifecycleAndPublicCatalogIntegration() throws Exception {
        // 1. Register Instructor
        String instructorToken = registerAndLogin(
                "Thầy Giáo Ba",
                "instructor.lifecycle@edualto.com",
                "Password123",
                "INSTRUCTOR",
                null,
                "Chuyên gia Lập trình Java Spring Boot",
                "10 năm kinh nghiệm phát triển phần mềm doanh nghiệp."
        );

        // 2. Create Course as Instructor (DRAFT)
        Map<String, Object> createReq = Map.of(
                "title", "Khóa Học Spring Boot 3 Chuyên Sâu",
                "tagline", "Xây dựng hệ thống backend hiệu năng cao",
                "description", "Chi tiết về Spring Security, JPA, Flyway, R2 Storage và PostgreSQL.",
                "price", 799000,
                "originalPrice", 1499000,
                "level", "ADVANCED",
                "language", "vi",
                "subtitleLanguages", List.of("en", "vi")
        );

        String createRes = postJsonAuth("/api/v1/instructor/courses", createReq, instructorToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Khóa Học Spring Boot 3 Chuyên Sâu"))
                .andExpect(jsonPath("$.data.slug").value("khoa-hoc-spring-boot-3-chuyen-sau"))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.price").value(799000))
                .andExpect(jsonPath("$.data.originalPrice").value(1499000))
                .andExpect(jsonPath("$.data.level").value("ADVANCED"))
                .andExpect(jsonPath("$.data.subtitleLanguages[0]").value("en"))
                .andExpect(jsonPath("$.data.subtitleLanguages[1]").value("vi"))
                .andReturn().getResponse().getContentAsString();

        JsonNode createdNode = objectMapper.readTree(createRes).get("data");
        String courseId = createdNode.get("id").asText();
        String slug = createdNode.get("slug").asText();

        // 3. Draft course must NOT be visible in public catalog or public slug endpoint
        mockMvc.perform(get("/api/v1/courses"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        mockMvc.perform(get("/api/v1/courses/" + slug))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COURSE_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/courses/" + slug + "/curriculum"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COURSE_NOT_FOUND"));

        // 4. Update Course Details & custom slug
        Map<String, Object> updateReq = Map.of(
                "title", "Khóa Học Spring Boot 3 Chuyên Sâu Cập Nhật",
                "slug", "spring-boot-3-chuyen-sau-pro",
                "tagline", "Xây dựng hệ thống Microservices & Monolith",
                "description", "Cập nhật nội dung toàn diện năm 2026.",
                "price", 899000,
                "originalPrice", 1699000,
                "level", "ADVANCED",
                "language", "vi",
                "subtitleLanguages", List.of("vi")
        );

        putJsonAuth("/api/v1/instructor/courses/" + courseId, updateReq, instructorToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Khóa Học Spring Boot 3 Chuyên Sâu Cập Nhật"))
                .andExpect(jsonPath("$.data.slug").value("spring-boot-3-chuyen-sau-pro"))
                .andExpect(jsonPath("$.data.price").value(899000))
                .andExpect(jsonPath("$.data.subtitleLanguages[0]").value("vi"))
                .andExpect(jsonPath("$.data.subtitleLanguages").isArray());

        // Existing published-course fixture for curriculum and catalog behavior.
        var publishedFixture = courseRepository.findById(UUID.fromString(courseId)).orElseThrow();
        publishedFixture.publish();
        courseRepository.save(publishedFixture);

        String sectionResponse = postJsonAuth(
                "/api/v1/instructor/courses/" + courseId + "/sections",
                Map.of("title", "Bắt đầu học", "description", "Nội dung chương"),
                instructorToken
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String sectionId = objectMapper.readTree(sectionResponse).get("data").get("id").asText();
        String textLessonResponse = postJsonAuth(
                "/api/v1/instructor/courses/" + courseId + "/sections/" + sectionId + "/lessons",
                Map.of("title", "Giới thiệu", "content", "PRIVATE_TEXT_PREVIEW", "lessonType", "TEXT", "durationSeconds", 90, "isPreview", true),
                instructorToken
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String textLessonId = objectMapper.readTree(textLessonResponse).get("data").get("id").asText();
        putJsonAuth(
                "/api/v1/instructor/courses/" + courseId + "/sections/" + sectionId + "/lessons/" + textLessonId,
                Map.of("title", "Giới thiệu", "content", "PRIVATE_TEXT_PREVIEW", "lessonType", "TEXT", "durationSeconds", 90, "isPreview", true, "status", "PUBLISHED"),
                instructorToken
        ).andExpect(status().isOk());

        String videoLessonResponse = postJsonAuth(
                "/api/v1/instructor/courses/" + courseId + "/sections/" + sectionId + "/lessons",
                Map.of("title", "Bài học video", "content", "PRIVATE_VIDEO_NOTES", "lessonType", "VIDEO", "durationSeconds", 240, "isPreview", true, "mediaKey", "private/videos/secret.mp4"),
                instructorToken
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String videoLessonId = objectMapper.readTree(videoLessonResponse).get("data").get("id").asText();
        putJsonAuth(
                "/api/v1/instructor/courses/" + courseId + "/sections/" + sectionId + "/lessons/" + videoLessonId,
                Map.of("title", "Bài học video", "content", "PRIVATE_VIDEO_NOTES", "lessonType", "VIDEO", "durationSeconds", 240, "isPreview", true, "mediaKey", "private/videos/secret.mp4", "status", "PUBLISHED"),
                instructorToken
        ).andExpect(status().isOk());

        String draftLessonResponse = postJsonAuth(
                "/api/v1/instructor/courses/" + courseId + "/sections/" + sectionId + "/lessons",
                Map.of("title", "Bản nháp", "content", "PRIVATE_DRAFT", "lessonType", "TEXT", "durationSeconds", 30, "isPreview", false),
                instructorToken
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String draftLessonId = objectMapper.readTree(draftLessonResponse).get("data").get("id").asText();

        // 6. Public Catalog now lists the published course
        mockMvc.perform(get("/api/v1/courses"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].slug").value("spring-boot-3-chuyen-sau-pro"))
                .andExpect(jsonPath("$.data[0].instructor.fullName").value("Thầy Giáo Ba"))
                .andExpect(jsonPath("$.meta.totalElements").value(1));

        // 7. Public Course Detail by slug returns published course details
        mockMvc.perform(get("/api/v1/courses/spring-boot-3-chuyen-sau-pro"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Khóa Học Spring Boot 3 Chuyên Sâu Cập Nhật"))
                .andExpect(jsonPath("$.data.description").value("Cập nhật nội dung toàn diện năm 2026."))
                .andExpect(jsonPath("$.data.instructor.fullName").value("Thầy Giáo Ba"));

        String curriculumBody = mockMvc.perform(get("/api/v1/courses/spring-boot-3-chuyen-sau-pro/curriculum"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections", hasSize(1)))
                .andExpect(jsonPath("$.data.sections[0].lessons", hasSize(2)))
                .andExpect(jsonPath("$.data.sections[0].lessons[0].title").value("Giới thiệu"))
                .andExpect(jsonPath("$.data.sections[0].lessons[0].preview").value(true))
                .andExpect(jsonPath("$.data.sections[0].lessons[0].textContent").doesNotExist())
                .andExpect(jsonPath("$.data.sections[0].lessons[1].preview").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(curriculumBody)
                .doesNotContain("PRIVATE_TEXT_PREVIEW")
                .doesNotContain("PRIVATE_VIDEO_NOTES")
                .doesNotContain("private/videos/secret.mp4")
                .doesNotContain("mediaKey")
                .doesNotContain("videoUrl");

        mockMvc.perform(get("/api/v1/courses/missing-course/curriculum"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COURSE_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/courses/spring-boot-3-chuyen-sau-pro/lessons/" + textLessonId + "/preview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(textLessonId))
                .andExpect(jsonPath("$.data.textContent").value("PRIVATE_TEXT_PREVIEW"))
                .andExpect(jsonPath("$.data.mediaKey").doesNotExist());
        mockMvc.perform(get("/api/v1/courses/missing-course/lessons/" + textLessonId + "/preview"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COURSE_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/courses/spring-boot-3-chuyen-sau-pro/lessons/" + videoLessonId + "/preview"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/courses/spring-boot-3-chuyen-sau-pro/lessons/" + draftLessonId + "/preview"))
                .andExpect(status().isNotFound());

        // 8. Public Filter tests
        // Match keyword
        mockMvc.perform(get("/api/v1/courses?keyword=Microservices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        // Unmatched keyword
        mockMvc.perform(get("/api/v1/courses?keyword=NonExistentSubject"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        // Filter by level
        mockMvc.perform(get("/api/v1/courses?level=ADVANCED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)));

        mockMvc.perform(get("/api/v1/courses?level=BEGINNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        // 9. Archive Course
        postJsonAuth("/api/v1/instructor/courses/" + courseId + "/archive", Map.of(), instructorToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ARCHIVED"));

        // 10. Archived course is removed from public catalog
        mockMvc.perform(get("/api/v1/courses"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        mockMvc.perform(get("/api/v1/courses/spring-boot-3-chuyen-sau-pro"))
                .andExpect(status().isNotFound());
    }

    @Test
    void studentCannotManageCoursesAndInstructorCannotEditOthersCourses() throws Exception {
        // Register Student
        String studentToken = registerAndLogin(
                "Nguyen Van Hoc Vien",
                "student.test@edualto.com",
                "Password123",
                "STUDENT",
                "Học lập trình",
                null,
                null
        );

        // Register Instructor 1
        String instructor1Token = registerAndLogin(
                "Giảng Viên 1",
                "instructor1@edualto.com",
                "Password123",
                "INSTRUCTOR",
                null,
                "Chuyên gia AI",
                "Bio"
        );

        // Register Instructor 2
        String instructor2Token = registerAndLogin(
                "Giảng Viên 2",
                "instructor2@edualto.com",
                "Password123",
                "INSTRUCTOR",
                null,
                "Chuyên gia DevOps",
                "Bio"
        );

        // Student tries to create course -> 403 Forbidden
        postJsonAuth("/api/v1/instructor/courses", Map.of(
                "title", "Khóa học của học viên",
                "description", "Mô tả",
                "price", 0
        ), studentToken).andExpect(status().isForbidden());

        // Instructor 1 creates course
        String createRes = postJsonAuth("/api/v1/instructor/courses", Map.of(
                "title", "Khóa Học Machine Learning",
                "description", "Mô tả ML",
                "price", 500000
        ), instructor1Token).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        String courseId = objectMapper.readTree(createRes).get("data").get("id").asText();

        // Instructor 2 tries to update Instructor 1's course -> 403 Forbidden
        putJsonAuth("/api/v1/instructor/courses/" + courseId, Map.of(
                "title", "Khóa Học Hack",
                "description", "Mô tả",
                "price", 100000
        ), instructor2Token).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED_COURSE_ACCESS"));

        // Instructor 2 tries to publish Instructor 1's course -> 403 Forbidden
        postJsonAuth("/api/v1/instructor/courses/" + courseId + "/publish", Map.of(), instructor2Token)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED_COURSE_ACCESS"));
    }

    @Test
    void instructorCanDeleteOwnedDraftWithCurriculumButCannotDeletePublishedCourse() throws Exception {
        String instructorToken = registerAndLogin(
                "Giảng viên xóa bản nháp",
                "instructor.course-delete@edualto.com",
                "Password123",
                "INSTRUCTOR",
                null,
                "Lập trình",
                "Giảng viên"
        );
        String otherInstructorToken = registerAndLogin(
                "Giảng viên khác",
                "instructor.course-delete-other@edualto.com",
                "Password123",
                "INSTRUCTOR",
                null,
                "Thiết kế",
                "Giảng viên"
        );
        String courseResponse = postJsonAuth("/api/v1/instructor/courses", Map.of(
                "title", "Khóa học bản nháp cần xóa",
                "description", "Nội dung chưa xuất bản"
        ), instructorToken)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String courseId = objectMapper.readTree(courseResponse).get("data").get("id").asText();

        String sectionResponse = postJsonAuth(
                "/api/v1/instructor/courses/" + courseId + "/sections",
                Map.of("title", "Chương bản nháp", "description", "Sẽ bị xóa cùng khóa học"),
                instructorToken
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String sectionId = objectMapper.readTree(sectionResponse).get("data").get("id").asText();
        String lessonResponse = postJsonAuth(
                "/api/v1/instructor/courses/" + courseId + "/sections/" + sectionId + "/lessons",
                Map.of("title", "Bài học bản nháp", "content", "Nội dung", "lessonType", "TEXT", "durationSeconds", 60),
                instructorToken
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String lessonId = objectMapper.readTree(lessonResponse).get("data").get("id").asText();
        UUID videoLessonId = UUID.randomUUID();
        String videoKey = "course-videos/" + courseId + "/" + videoLessonId + "/" + UUID.randomUUID() + ".mp4";
        Lesson videoLesson = lessonRepository.save(new Lesson(videoLessonId, UUID.fromString(sectionId),
                "Video bản nháp", "video-ban-nhap", null, null, LessonType.VIDEO, 2, 120, false,
                videoKey, LessonStatus.DRAFT));

        mockMvc.perform(delete("/api/v1/instructor/courses/" + courseId)
                        .header("Authorization", "Bearer " + otherInstructorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/instructor/courses/" + courseId)
                        .header("Authorization", "Bearer " + instructorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());
        assertThat(courseRepository.existsById(UUID.fromString(courseId))).isFalse();
        assertThat(sectionRepository.existsById(UUID.fromString(sectionId))).isFalse();
        assertThat(lessonRepository.existsById(UUID.fromString(lessonId))).isFalse();
        assertThat(lessonRepository.existsById(videoLesson.getId())).isFalse();
        verify(storageService).deleteObject(videoKey);
        assertThat(mockMvc.perform(get("/api/v1/instructor/courses/" + courseId)
                        .header("Authorization", "Bearer " + instructorToken))
                .andReturn().getResponse().getStatus()).isEqualTo(404);

        String publishedResponse = postJsonAuth("/api/v1/instructor/courses", Map.of(
                "title", "Khóa học không thể xóa sau xuất bản",
                "description", "Cần lưu lịch sử học tập"
        ), instructorToken).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String publishedId = objectMapper.readTree(publishedResponse).get("data").get("id").asText();
        var publishedFixture = courseRepository.findById(UUID.fromString(publishedId)).orElseThrow();
        publishedFixture.publish();
        courseRepository.save(publishedFixture);
        mockMvc.perform(delete("/api/v1/instructor/courses/" + publishedId)
                        .header("Authorization", "Bearer " + instructorToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COURSE_CANNOT_BE_DELETED"));
        assertThat(courseRepository.existsById(UUID.fromString(publishedId))).isTrue();
    }

    @Test
    void instructorThumbnailUploadUrlIntegration() throws Exception {
        String instructorToken = registerAndLogin(
                "Giảng Viên Thumbnail",
                "instructor.thumbnail@edualto.com",
                "Password123",
                "INSTRUCTOR",
                null,
                "Chuyên gia Design",
                "Bio"
        );

        postJsonAuth("/api/v1/instructor/courses/thumbnail-upload-url", Map.of(
                "contentType", "image/png",
                "contentLength", 1024
        ), instructorToken)
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.error.code").value("DIRECT_IMAGE_UPLOAD_DISABLED"));
    }
}
