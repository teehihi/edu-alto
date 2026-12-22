package com.edualto.admin.service;

import com.edualto.common.exception.BusinessException;
import com.edualto.course.domain.Course;
import com.edualto.course.domain.CourseStatus;
import com.edualto.course.repository.CourseRepository;
import com.edualto.profile.repository.InstructorProfileRepository;
import com.edualto.user.domain.RoleName;
import com.edualto.user.domain.User;
import com.edualto.user.domain.UserStatus;
import com.edualto.user.repository.UserRepository;
import com.edualto.user.service.UserService;
import java.util.List;
import java.util.UUID;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApprovalService {
    private final UserService userService;
    private final UserRepository users;
    private final CourseRepository courses;
    private final InstructorProfileRepository profiles;
    private final ApplicationEventPublisher events;

    public ApprovalService(UserService userService, UserRepository users, CourseRepository courses, InstructorProfileRepository profiles, ApplicationEventPublisher events) {
        this.userService = userService;
        this.users = users;
        this.courses = courses;
        this.profiles = profiles;
        this.events = events;
    }

    public record InstructorRequest(UUID id, String name, String email, String expertise) {}
    public record CourseRequest(UUID id, String title, String description, UUID instructorId) {}

    @Transactional(readOnly = true)
    public List<InstructorRequest> instructors(UUID adminId) {
        userService.requireActiveAdmin(adminId);
        return users.findAllByStatus(UserStatus.PENDING_APPROVAL).stream()
                .filter(user -> user.getRoles().stream().anyMatch(role -> role.getName() == RoleName.INSTRUCTOR))
                .map(user -> new InstructorRequest(user.getId(), user.getFullName(), user.getEmail(), profiles.findById(user.getId()).map(profile -> profile.getExpertise()).orElse(""))).toList();
    }

    @Transactional
    public void reviewInstructor(UUID adminId, UUID userId, boolean approved, String reason) {
        userService.requireActiveAdmin(adminId);
        User user = users.findByIdForUpdate(userId).orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Không tìm thấy tài khoản"));
        if (user.getStatus() != UserStatus.PENDING_APPROVAL || user.getRoles().stream().noneMatch(role -> role.getName() == RoleName.INSTRUCTOR)) {
            throw new BusinessException(HttpStatus.CONFLICT, "INSTRUCTOR_NOT_PENDING", "Tài khoản không chờ phê duyệt");
        }
        if (!approved && (reason == null || reason.isBlank() || reason.trim().length() > 1000)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "REJECTION_REASON_REQUIRED", "Vui lòng nhập lý do từ chối (tối đa 1000 ký tự).");
        }
        user.setInstructorRejectionReason(approved ? null : reason.trim());
        if (approved) user.activate();
        else user.setStatus(UserStatus.REJECTED);
        users.save(user);
        events.publishEvent(new InstructorApprovalEmail.Decision(user.getEmail(), approved, approved ? null : reason.trim()));
    }

    @Transactional(readOnly = true)
    public List<CourseRequest> courses(UUID adminId) {
        userService.requireActiveAdmin(adminId);
        return courses.findAllByStatus(CourseStatus.PENDING_APPROVAL).stream()
                .map(course -> new CourseRequest(course.getId(), course.getTitle(), course.getDescription(), course.getInstructorId())).toList();
    }

    @Caching(evict = {
            @CacheEvict(value = "courses:catalog", allEntries = true),
            @CacheEvict(value = "courses:detail", allEntries = true),
            @CacheEvict(value = "courses:curriculum", allEntries = true)
    })
    @Transactional
    public void reviewCourse(UUID adminId, UUID courseId, boolean approved) {
        userService.requireActiveAdmin(adminId);
        Course course = courses.findByIdForUpdate(courseId).orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "COURSE_NOT_FOUND", "Không tìm thấy khóa học"));
        if (course.getStatus() != CourseStatus.PENDING_APPROVAL) {
            throw new BusinessException(HttpStatus.CONFLICT, "COURSE_NOT_PENDING", "Khóa học không chờ phê duyệt");
        }
        if (approved) course.publish();
        else course.rejectApproval();
        courses.save(course);
    }
}
