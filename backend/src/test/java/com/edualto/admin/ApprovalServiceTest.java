package com.edualto.admin;

import com.edualto.admin.service.ApprovalService;
import com.edualto.admin.service.InstructorApprovalEmail;
import org.springframework.context.ApplicationEventPublisher;
import com.edualto.common.exception.BusinessException;
import com.edualto.course.domain.Course;
import com.edualto.course.domain.CourseStatus;
import com.edualto.course.repository.CourseRepository;
import com.edualto.profile.repository.InstructorProfileRepository;
import com.edualto.user.domain.Role;
import com.edualto.user.domain.RoleName;
import com.edualto.user.domain.User;
import com.edualto.user.domain.UserStatus;
import com.edualto.user.repository.UserRepository;
import com.edualto.user.service.UserService;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApprovalServiceTest {
    @Mock UserService userService;
    @Mock UserRepository users;
    @Mock CourseRepository courses;
    @Mock InstructorProfileRepository profiles;
    @Mock ApplicationEventPublisher events;
    ApprovalService service;
    UUID admin = UUID.randomUUID();

    @BeforeEach void setUp() { service = new ApprovalService(userService, users, courses, profiles, events); }

    @Test void approveVerifiedInstructor() {
        User user = new User("Instructor", "a@example.com", "hash");
        user.addRole(new Role(RoleName.INSTRUCTOR, "Instructor"));
        user.awaitInstructorApproval();
        when(users.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
        service.reviewInstructor(admin, user.getId(), true);
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        verify(userService).requireActiveAdmin(admin);
        verify(events).publishEvent(new InstructorApprovalEmail.Decision(user.getEmail(), true));
    }

    @Test void rejectInstructorIsVisibleAsRejected() {
        User user = new User("Instructor", "rejected@example.com", "hash");
        user.addRole(new Role(RoleName.INSTRUCTOR, "Instructor"));
        user.awaitInstructorApproval();
        when(users.findByIdForUpdate(user.getId())).thenReturn(Optional.of(user));
        service.reviewInstructor(admin, user.getId(), false);
        assertThat(user.getStatus()).isEqualTo(UserStatus.REJECTED);
        verify(events).publishEvent(new InstructorApprovalEmail.Decision(user.getEmail(), false));
    }

    @Test void rejectPendingCourseRecordsRejection() {
        Course course = new Course(UUID.randomUUID(), UUID.randomUUID(), "Title", "title", null, "Description", BigDecimal.ZERO, null, null, "vi", null);
        course.requestApproval();
        when(courses.findByIdForUpdate(course.getId())).thenReturn(Optional.of(course));
        service.reviewCourse(admin, course.getId(), false);
        assertThat(course.getStatus()).isEqualTo(CourseStatus.REJECTED);
    }

    @Test void cannotApproveUnsubmittedCourse() {
        Course course = new Course(UUID.randomUUID(), UUID.randomUUID(), "Title", "title", null, "Description", BigDecimal.ZERO, null, null, "vi", null);
        when(courses.findByIdForUpdate(course.getId())).thenReturn(Optional.of(course));
        assertThatThrownBy(() -> service.reviewCourse(admin, course.getId(), true)).isInstanceOf(BusinessException.class);
        verify(courses, never()).save(course);
    }
}
