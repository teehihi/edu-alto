package com.edualto.admin.controller;

import com.edualto.admin.service.ApprovalService;
import com.edualto.admin.dto.RejectInstructorRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestBody;
import com.edualto.common.api.ApiResponse;
import com.edualto.common.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/approvals")
public class AdminApprovalController {
    private final ApprovalService approvals;

    public AdminApprovalController(ApprovalService approvals) { this.approvals = approvals; }

    @GetMapping("/instructors")
    public ApiResponse<List<ApprovalService.InstructorRequest>> instructors(@AuthenticationPrincipal AuthenticatedUser user) {
        return ApiResponse.ok(approvals.instructors(user.id()));
    }

    @PostMapping("/instructors/{id}/approve")
    public ApiResponse<Void> approveInstructor(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        approvals.reviewInstructor(user.id(), id, true, null); return ApiResponse.ok();
    }

    @PostMapping("/instructors/{id}/reject")
    public ApiResponse<Void> rejectInstructor(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody RejectInstructorRequest request) {
        approvals.reviewInstructor(user.id(), id, false, request.reason()); return ApiResponse.ok();
    }

    @GetMapping("/courses")
    public ApiResponse<List<ApprovalService.CourseRequest>> courses(@AuthenticationPrincipal AuthenticatedUser user) {
        return ApiResponse.ok(approvals.courses(user.id()));
    }

    @PostMapping("/courses/{id}/approve")
    public ApiResponse<Void> approveCourse(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        approvals.reviewCourse(user.id(), id, true); return ApiResponse.ok();
    }

    @PostMapping("/courses/{id}/reject")
    public ApiResponse<Void> rejectCourse(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        approvals.reviewCourse(user.id(), id, false); return ApiResponse.ok();
    }
}
