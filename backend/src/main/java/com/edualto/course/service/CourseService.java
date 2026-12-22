package com.edualto.course.service;

import com.edualto.common.config.RedisCacheConfig;
import com.edualto.common.exception.BusinessException;
import com.edualto.common.util.SlugUtils;
import com.edualto.course.domain.Course;
import com.edualto.course.domain.CourseLevel;
import com.edualto.course.domain.CourseStatus;
import com.edualto.course.dto.CourseCatalogResponse;
import com.edualto.course.dto.CourseDetailResponse;
import com.edualto.course.dto.CourseInstructorSummaryResponse;
import com.edualto.course.dto.CourseListItemResponse;
import com.edualto.course.dto.CourseThumbnailUploadResponse;
import com.edualto.course.dto.CourseThumbnailUploadUrlRequest;
import com.edualto.course.dto.CourseThumbnailUploadUrlResponse;
import com.edualto.course.dto.CreateCourseRequest;
import com.edualto.course.dto.InstructorCourseResponse;
import com.edualto.course.dto.UpdateCourseRequest;
import com.edualto.course.repository.CourseRepository;
import com.edualto.course.repository.CourseSpecification;
import com.edualto.course.repository.LessonRepository;
import com.edualto.course.repository.SectionRepository;
import com.edualto.profile.domain.Profile;
import com.edualto.profile.repository.ProfileRepository;
import com.edualto.storage.infrastructure.ImageWebpProcessor;
import com.edualto.storage.service.StorageService;
import com.edualto.storage.service.StorageCleanupService;
import com.edualto.user.domain.RoleName;
import com.edualto.user.domain.User;
import com.edualto.user.domain.UserStatus;
import com.edualto.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CourseService {

    private static final Logger log = LoggerFactory.getLogger(CourseService.class);

    private static final Set<String> ALLOWED_THUMBNAIL_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp"
    );
    private static final long MAX_THUMBNAIL_SIZE_BYTES = 5L * 1024 * 1024; // 5 MB

    private final CourseRepository courseRepository;
    private final UserRepository userRepository;
    private final ProfileRepository profileRepository;
    private final StorageService storageService;
    private final SectionRepository sectionRepository;
    private final LessonRepository lessonRepository;
    private final StorageCleanupService storageCleanup;
    private final ImageWebpProcessor imageWebpProcessor;

    public CourseService(
            CourseRepository courseRepository,
            UserRepository userRepository,
            ProfileRepository profileRepository,
            StorageService storageService,
            SectionRepository sectionRepository,
            LessonRepository lessonRepository,
            StorageCleanupService storageCleanup,
            ImageWebpProcessor imageWebpProcessor
    ) {
        this.courseRepository = courseRepository;
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.storageService = storageService;
        this.sectionRepository = sectionRepository;
        this.lessonRepository = lessonRepository;
        this.storageCleanup = storageCleanup;
        this.imageWebpProcessor = imageWebpProcessor;
    }

    // ==========================================
    // Public Catalog Methods
    // ==========================================

    @Cacheable(
            value = RedisCacheConfig.CACHE_COURSES_CATALOG,
            key = "{#keyword, #level, #minPrice, #maxPrice, #isFree, #language, #instructorId, #sortBy, #page, #size}"
    )
    @Transactional(readOnly = true)
    public CourseCatalogResponse getPublicCatalog(
            String keyword,
            CourseLevel level,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Boolean isFree,
            String language,
            UUID instructorId,
            String sortBy,
            int page,
            int size
    ) {
        Sort sort = resolveCatalogSort(sortBy);
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.max(size, 1), sort);

        Specification<Course> spec = CourseSpecification.buildPublicCatalogSpec(
                keyword,
                level,
                minPrice,
                maxPrice,
                isFree,
                language,
                instructorId
        );

        Page<Course> coursesPage = courseRepository.findAll(spec, pageable);
        if (coursesPage.isEmpty()) {
            return new CourseCatalogResponse(List.of(), coursesPage.getNumber(), coursesPage.getSize(), 0, 0);
        }

        Set<UUID> instructorIds = coursesPage.getContent().stream()
                .map(Course::getInstructorId)
                .collect(Collectors.toSet());

        Map<UUID, CourseInstructorSummaryResponse> instructorMap = resolveInstructorSummaries(instructorIds);

        List<CourseListItemResponse> items = coursesPage.getContent().stream().map(course -> {
            String thumbnailUrl = resolveThumbnailUrl(course.getThumbnailKey());
            CourseInstructorSummaryResponse instructor = instructorMap.get(course.getInstructorId());
            return new CourseListItemResponse(
                    course.getId(),
                    course.getTitle(),
                    course.getSlug(),
                    course.getTagline(),
                    thumbnailUrl,
                    course.getPrice(),
                    course.getOriginalPrice(),
                    course.getLevel(),
                    course.getLanguage(),
                    course.getStatus(),
                    course.getPublishedAt(),
                    instructor
            );
        }).toList();

        return new CourseCatalogResponse(
                items,
                coursesPage.getNumber(),
                coursesPage.getSize(),
                coursesPage.getTotalElements(),
                coursesPage.getTotalPages()
        );
    }

    @Cacheable(value = RedisCacheConfig.CACHE_COURSES_DETAIL, key = "#slug")
    @Transactional(readOnly = true)
    public CourseDetailResponse getPublicCourseBySlug(String slug) {
        if (slug == null || slug.isBlank()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "COURSE_NOT_FOUND", "Không tìm thấy khóa học");
        }

        Course course = courseRepository.findBySlugAndStatus(slug.trim(), CourseStatus.PUBLISHED)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "COURSE_NOT_FOUND", "Không tìm thấy khóa học"));

        Map<UUID, CourseInstructorSummaryResponse> instructorMap = resolveInstructorSummaries(Set.of(course.getInstructorId()));
        CourseInstructorSummaryResponse instructor = instructorMap.get(course.getInstructorId());
        String thumbnailUrl = resolveThumbnailUrl(course.getThumbnailKey());

        return new CourseDetailResponse(
                course.getId(),
                course.getTitle(),
                course.getSlug(),
                course.getTagline(),
                course.getDescription(),
                thumbnailUrl,
                course.getPrice(),
                course.getOriginalPrice(),
                course.getLevel(),
                course.getLanguage(),
                course.getStatus(),
                course.getPublishedAt(),
                course.getCreatedAt(),
                course.getUpdatedAt(),
                instructor
        );
    }

    // ==========================================
    // Instructor Management Methods
    // ==========================================

    @Caching(evict = {
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CATALOG, allEntries = true)
    })
    @Transactional
    public InstructorCourseResponse createCourse(UUID instructorId, CreateCourseRequest request) {
        validateInstructor(instructorId);
        validateCoursePrices(request.price(), request.originalPrice());

        String slug = resolveUniqueSlug(request.slug(), request.title(), null);

        Course course = new Course(
                UUID.randomUUID(),
                instructorId,
                request.title().trim(),
                slug,
                request.tagline() != null ? request.tagline().trim() : null,
                request.description().trim(),
                request.price() != null ? request.price() : BigDecimal.ZERO,
                request.originalPrice(),
                request.level() != null ? request.level() : CourseLevel.ALL_LEVELS,
                request.language() != null && !request.language().isBlank() ? request.language().trim() : "vi",
                request.thumbnailKey() != null ? request.thumbnailKey().trim() : null
        );
        course.setSubtitleLanguages(request.subtitleLanguages());

        course = courseRepository.save(course);
        return toInstructorCourseResponse(course);
    }

    @Transactional(readOnly = true)
    public Page<InstructorCourseResponse> getInstructorCourses(
            UUID instructorId,
            CourseStatus status,
            int page,
            int size
    ) {
        validateInstructor(instructorId);
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.max(size, 1), Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<Course> coursesPage = (status != null)
                ? courseRepository.findAllByInstructorIdAndStatus(instructorId, status, pageable)
                : courseRepository.findAllByInstructorId(instructorId, pageable);

        return coursesPage.map(this::toInstructorCourseResponse);
    }

    @Transactional(readOnly = true)
    public InstructorCourseResponse getInstructorCourseById(UUID instructorId, UUID courseId) {
        Course course = getCourseAndCheckOwnership(instructorId, courseId);
        return toInstructorCourseResponse(course);
    }

    @Caching(evict = {
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CATALOG, allEntries = true),
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_DETAIL, allEntries = true),
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CURRICULUM, allEntries = true)
    })
    @Transactional
    public InstructorCourseResponse updateCourse(UUID instructorId, UUID courseId, UpdateCourseRequest request) {
        Course course = courseRepository.findByIdForUpdate(courseId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "COURSE_NOT_FOUND", "Không tìm thấy khóa học"));
        if (!course.getInstructorId().equals(instructorId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "UNAUTHORIZED_COURSE_ACCESS", "Bạn không có quyền thao tác trên khóa học này");
        }
        if (course.getStatus() == CourseStatus.PENDING_APPROVAL) {
            throw new BusinessException(HttpStatus.CONFLICT, "COURSE_PENDING_APPROVAL", "Không thể sửa khóa học đang chờ phê duyệt.");
        }
        validateCoursePrices(request.price(), request.originalPrice());

        String targetSlug = course.getSlug();
        if (request.slug() != null && !request.slug().isBlank()) {
            String candidateSlug = SlugUtils.toSlug(request.slug());
            if (candidateSlug.isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SLUG", "Đường dẫn khóa học không hợp lệ");
            }
            if (courseRepository.existsBySlugAndIdNot(candidateSlug, courseId)) {
                throw new BusinessException(HttpStatus.CONFLICT, "DUPLICATE_SLUG", "Đường dẫn khóa học (slug) đã tồn tại");
            }
            targetSlug = candidateSlug;
        } else if (!course.getTitle().equalsIgnoreCase(request.title().trim()) && (request.slug() == null)) {
            // Title changed and no explicit slug provided: regenerate slug if course is still DRAFT
            if (course.getStatus() == CourseStatus.DRAFT) {
                targetSlug = resolveUniqueSlug(null, request.title(), courseId);
            }
        }

        course.update(
                request.title().trim(),
                targetSlug,
                request.tagline() != null ? request.tagline().trim() : null,
                request.description().trim(),
                request.price() != null ? request.price() : BigDecimal.ZERO,
                request.originalPrice(),
                request.level() != null ? request.level() : CourseLevel.ALL_LEVELS,
                request.language() != null && !request.language().isBlank() ? request.language().trim() : "vi",
                request.thumbnailKey() != null ? request.thumbnailKey().trim() : null
        );
        if (request.subtitleLanguages() != null) {
            course.setSubtitleLanguages(request.subtitleLanguages());
        }

        course = courseRepository.save(course);
        return toInstructorCourseResponse(course);
    }

    @Caching(evict = {
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CATALOG, allEntries = true),
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_DETAIL, allEntries = true),
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CURRICULUM, allEntries = true)
    })
    @Transactional
    public InstructorCourseResponse publishCourse(UUID instructorId, UUID courseId) {
        Course course = courseRepository.findByIdForUpdate(courseId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "COURSE_NOT_FOUND", "Không tìm thấy khóa học"));
        if (!course.getInstructorId().equals(instructorId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "UNAUTHORIZED_COURSE_ACCESS", "Bạn không có quyền thao tác trên khóa học này");
        }

        if (course.getTitle() == null || course.getTitle().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_COURSE_DATA", "Khóa học phải có tiêu đề trước khi xuất bản");
        }
        if (course.getDescription() == null || course.getDescription().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_COURSE_DATA", "Khóa học phải có mô tả trước khi xuất bản");
        }
        if (course.getPrice() == null || course.getPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_COURSE_PRICE", "Giá khóa học không hợp lệ");
        }

        if (course.getStatus() != CourseStatus.DRAFT && course.getStatus() != CourseStatus.REJECTED) {
            throw new BusinessException(HttpStatus.CONFLICT, "COURSE_NOT_DRAFT", "Chỉ có thể gửi duyệt khóa học bản nháp.");
        }
        List<UUID> sectionIds = sectionRepository.findAllByCourseIdOrderByPositionAsc(courseId).stream()
                .map(section -> section.getId()).toList();
        if (sectionIds.isEmpty() || lessonRepository.findAllBySectionIdInOrderByPositionAsc(sectionIds).isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "COURSE_CURRICULUM_REQUIRED", "Khóa học cần ít nhất một chương và một bài học trước khi gửi duyệt.");
        }
        course.requestApproval();
        course = courseRepository.save(course);
        return toInstructorCourseResponse(course);
    }

    @Caching(evict = {
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CATALOG, allEntries = true),
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_DETAIL, allEntries = true),
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CURRICULUM, allEntries = true)
    })
    @Transactional
    public InstructorCourseResponse archiveCourse(UUID instructorId, UUID courseId) {
        Course course = getCourseAndCheckOwnership(instructorId, courseId);
        if (course.getStatus() == CourseStatus.PENDING_APPROVAL) {
            throw new BusinessException(HttpStatus.CONFLICT, "COURSE_PENDING_APPROVAL", "Không thể lưu trữ khóa học đang chờ phê duyệt.");
        }
        course.archive();
        course = courseRepository.save(course);
        return toInstructorCourseResponse(course);
    }

    @Caching(evict = {
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CATALOG, allEntries = true),
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_DETAIL, allEntries = true),
            @CacheEvict(value = RedisCacheConfig.CACHE_COURSES_CURRICULUM, allEntries = true)
    })
    @Transactional
    public void deleteDraftCourse(UUID instructorId, UUID courseId) {
        Course course = getCourseAndCheckOwnership(instructorId, courseId);
        if (course.getStatus() != CourseStatus.DRAFT && course.getStatus() != CourseStatus.REJECTED) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "COURSE_CANNOT_BE_DELETED",
                    "Chỉ có thể xóa khóa học bản nháp chưa xuất bản. Hãy lưu trữ khóa học đã xuất bản để giữ lịch sử học tập."
            );
        }
        List<UUID> sectionIds = sectionRepository.findAllByCourseIdOrderByPositionAsc(courseId).stream()
                .map(section -> section.getId())
                .toList();
        if (!sectionIds.isEmpty()) {
            List<String> videoKeys = lessonRepository.findAllBySectionIdInOrderByPositionAsc(sectionIds).stream()
                    .map(lesson -> lesson.getMediaKey())
                    .filter(key -> key != null && key.startsWith("course-videos/"))
                    .toList();
            storageCleanup.deleteAfterCommit(videoKeys);
        }
        courseRepository.delete(course);
    }

    @Transactional(readOnly = true)
    public CourseThumbnailUploadUrlResponse generateThumbnailUploadUrl(UUID instructorId, CourseThumbnailUploadUrlRequest request) {
        validateInstructor(instructorId);
        throw directImageUploadDisabled();
    }

    public CourseThumbnailUploadResponse uploadThumbnail(UUID instructorId, String requestedContentType, byte[] data) {
        validateInstructor(instructorId);

        String contentType = requestedContentType != null ? requestedContentType.trim().toLowerCase() : "";
        if (!ALLOWED_THUMBNAIL_CONTENT_TYPES.contains(contentType)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CONTENT_TYPE",
                    "Định dạng hình ảnh không được hỗ trợ. Vui lòng chọn JPEG, PNG hoặc WebP."
            );
        }
        if (data == null || data.length == 0 || data.length > MAX_THUMBNAIL_SIZE_BYTES) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_SIZE",
                    "Ảnh bìa khóa học phải có dung lượng từ 1 byte đến 5MB."
            );
        }

        byte[] webpBytes = imageWebpProcessor.normalize(data, contentType, 1600);
        String objectKey = "courses/thumbnails/" + instructorId + "/" + UUID.randomUUID() + ".webp";
        storageService.putObject(objectKey, "image/webp", webpBytes);
        return new CourseThumbnailUploadResponse(objectKey);
    }

    // ==========================================
    // Internal Helper Methods
    // ==========================================

    private BusinessException directImageUploadDisabled() {
        return new BusinessException(
                HttpStatus.GONE,
                "DIRECT_IMAGE_UPLOAD_DISABLED",
                "Tải ảnh trực tiếp lên hệ thống lưu trữ đã tắt để chuẩn hóa ảnh an toàn. Vui lòng dùng biểu mẫu tải ảnh."
        );
    }

    private void validateInstructor(UUID instructorId) {
        User user = userRepository.findById(instructorId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Không tìm thấy người dùng"));

        boolean isInstructor = user.getRoles().stream()
                .anyMatch(role -> role.getName() == RoleName.INSTRUCTOR || role.getName() == RoleName.ADMIN);
        if (user.getStatus() != UserStatus.ACTIVE || !isInstructor) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền giảng viên để thực hiện thao tác này");
        }
    }

    private Course getCourseAndCheckOwnership(UUID instructorId, UUID courseId) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "COURSE_NOT_FOUND", "Không tìm thấy khóa học"));

        if (!course.getInstructorId().equals(instructorId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "UNAUTHORIZED_COURSE_ACCESS", "Bạn không có quyền thao tác trên khóa học này");
        }
        return course;
    }

    private void validateCoursePrices(BigDecimal price, BigDecimal originalPrice) {
        if (price != null && price.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_COURSE_PRICE", "Giá khóa học không được nhỏ hơn 0");
        }
        if (originalPrice != null) {
            if (originalPrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_COURSE_PRICE", "Giá gốc khóa học không được nhỏ hơn 0");
            }
            if (price != null && originalPrice.compareTo(price) < 0) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_COURSE_PRICE", "Giá gốc phải lớn hơn hoặc bằng giá bán");
            }
        }
    }

    private String resolveUniqueSlug(String explicitSlug, String title, UUID currentCourseId) {
        if (explicitSlug != null && !explicitSlug.isBlank()) {
            String slug = SlugUtils.toSlug(explicitSlug);
            if (slug.isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SLUG", "Đường dẫn khóa học không hợp lệ");
            }
            boolean exists = (currentCourseId != null)
                    ? courseRepository.existsBySlugAndIdNot(slug, currentCourseId)
                    : courseRepository.existsBySlug(slug);
            if (exists) {
                throw new BusinessException(HttpStatus.CONFLICT, "DUPLICATE_SLUG", "Đường dẫn khóa học (slug) đã tồn tại");
            }
            return slug;
        }

        String baseSlug = SlugUtils.toSlug(title);
        if (baseSlug.isBlank()) {
            baseSlug = "khoa-hoc-" + UUID.randomUUID().toString().substring(0, 8);
        }

        String candidateSlug = baseSlug;
        int counter = 1;
        while (true) {
            boolean exists = (currentCourseId != null)
                    ? courseRepository.existsBySlugAndIdNot(candidateSlug, currentCourseId)
                    : courseRepository.existsBySlug(candidateSlug);
            if (!exists) {
                return candidateSlug;
            }
            candidateSlug = baseSlug + "-" + counter;
            counter++;
        }
    }

    private Sort resolveCatalogSort(String sortBy) {
        if (sortBy == null || sortBy.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "publishedAt");
        }
        return switch (sortBy.toLowerCase()) {
            case "price_asc", "priceasc" -> Sort.by(Sort.Direction.ASC, "price");
            case "price_desc", "pricedesc" -> Sort.by(Sort.Direction.DESC, "price");
            case "title_asc", "titleasc" -> Sort.by(Sort.Direction.ASC, "title");
            case "oldest" -> Sort.by(Sort.Direction.ASC, "publishedAt");
            default -> Sort.by(Sort.Direction.DESC, "publishedAt");
        };
    }

    private Map<UUID, CourseInstructorSummaryResponse> resolveInstructorSummaries(Set<UUID> instructorIds) {
        if (instructorIds == null || instructorIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<UUID, User> users = userRepository.findAllById(instructorIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        Map<UUID, Profile> profiles = profileRepository.findAllById(instructorIds).stream()
                .collect(Collectors.toMap(Profile::getUserId, Function.identity()));

        return instructorIds.stream().collect(Collectors.toMap(
                Function.identity(),
                id -> {
                    User user = users.get(id);
                    Profile profile = profiles.get(id);
                    String fullName = user != null ? user.getFullName() : "Giảng viên EduAlto";
                    String avatarUrl = (profile != null && profile.getAvatarKey() != null)
                            ? storageService.getPublicUrl(profile.getAvatarKey())
                            : null;
                    String headline = profile != null ? profile.getHeadline() : null;
                    String customHandle = profile != null ? profile.getCustomHandle() : null;
                    return new CourseInstructorSummaryResponse(id, fullName, avatarUrl, headline, customHandle);
                }
        ));
    }

    private String resolveThumbnailUrl(String thumbnailKey) {
        if (thumbnailKey == null || thumbnailKey.isBlank()) {
            return null;
        }
        return storageService.getPublicUrl(thumbnailKey);
    }

    private InstructorCourseResponse toInstructorCourseResponse(Course course) {
        String thumbnailUrl = resolveThumbnailUrl(course.getThumbnailKey());
        return new InstructorCourseResponse(
                course.getId(),
                course.getTitle(),
                course.getSlug(),
                course.getTagline(),
                course.getDescription(),
                course.getThumbnailKey(),
                thumbnailUrl,
                course.getPrice(),
                course.getOriginalPrice(),
                course.getLevel(),
                course.getLanguage(),
                course.getSubtitleLanguages(),
                course.getStatus(),
                course.getCreatedAt(),
                course.getUpdatedAt(),
                course.getPublishedAt()
        );
    }
}
