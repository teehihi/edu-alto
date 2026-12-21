package com.edualto.analytics.controller;

import com.edualto.analytics.dto.StudySupport;
import com.edualto.analytics.service.StudySupportService;
import com.edualto.common.api.ApiResponse;
import com.edualto.common.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StudySupportController {
    private static final String LEARNER = "/api/v1/me/learning-analytics/early-support";
    private static final String INSTRUCTOR =
            "/api/v1/instructor/analytics/courses/{courseId}/students/{studentId}/early-support";

    private final StudySupportService service;

    public StudySupportController(StudySupportService service) {
        this.service = service;
    }

    @GetMapping(LEARNER)
    @Operation(summary = "Bài học nên tiếp tục và tùy chọn email nhắc học")
    public ApiResponse<StudySupport.Overview> overview(@AuthenticationPrincipal AuthenticatedUser user) {
        return ApiResponse.ok(service.overview(user.id()));
    }

    @PutMapping(LEARNER + "/email-preference")
    @Operation(summary = "Bật hoặc tắt email nhắc học cho chính mình")
    public ApiResponse<StudySupport.EmailPreference> preference(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody StudySupport.EmailPreference preference) {
        return ApiResponse.ok(service.preference(user.id(), preference.emailOptOut()));
    }

    @GetMapping(INSTRUCTOR)
    @Operation(summary = "Xem trước lời nhắc cho một học viên đã ghi danh")
    public ApiResponse<StudySupport.Preview> preview(@AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID courseId, @PathVariable UUID studentId) {
        return ApiResponse.ok(service.preview(user.id(), courseId, studentId));
    }

    @PostMapping(INSTRUCTOR)
    @Operation(summary = "Duyệt lời nhắc cho một học viên, cách nhau ít nhất bảy ngày mỗi khóa")
    public ApiResponse<StudySupport.Status> approve(@AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID courseId, @PathVariable UUID studentId, @Valid @RequestBody StudySupport.Approval approval) {
        return ApiResponse.ok(service.approve(user.id(), courseId, studentId, approval));
    }
}
