package com.edualto.learning.controller;

import com.edualto.common.api.ApiResponse;
import com.edualto.common.security.AuthenticatedUser;
import com.edualto.learning.dto.VideoCheckpointAnswerRequest;
import com.edualto.learning.dto.VideoCheckpointResponse;
import com.edualto.learning.dto.VideoCheckpointUpdateRequest;
import com.edualto.learning.service.VideoCheckpointService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class VideoCheckpointController {
    private final VideoCheckpointService checkpoints;

    public VideoCheckpointController(VideoCheckpointService checkpoints) {
        this.checkpoints = checkpoints;
    }

    @GetMapping("/instructor/courses/{courseId}/lessons/{lessonId}/video-checkpoints")
    public ApiResponse<List<VideoCheckpointResponse>> listForInstructor(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID courseId,
            @PathVariable UUID lessonId
    ) {
        return ApiResponse.ok(checkpoints.listForInstructor(principal.id(), courseId, lessonId));
    }

    @PutMapping("/instructor/courses/{courseId}/lessons/{lessonId}/video-checkpoints")
    public ApiResponse<List<VideoCheckpointResponse>> replaceForInstructor(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID courseId,
            @PathVariable UUID lessonId,
            @Valid @RequestBody VideoCheckpointUpdateRequest request
    ) {
        return ApiResponse.ok(checkpoints.replaceForInstructor(principal.id(), courseId, lessonId, request));
    }

    @GetMapping("/lessons/{lessonId}/video-checkpoints")
    public ApiResponse<List<VideoCheckpointResponse>> listForLearner(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID lessonId
    ) {
        return ApiResponse.ok(checkpoints.listForLearner(principal.id(), lessonId));
    }

    @PostMapping("/lessons/{lessonId}/video-checkpoints/{checkpointId}/answer")
    public ApiResponse<VideoCheckpointResponse> answer(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID lessonId,
            @PathVariable UUID checkpointId,
            @Valid @RequestBody VideoCheckpointAnswerRequest request
    ) {
        return ApiResponse.ok(checkpoints.answer(principal.id(), lessonId, checkpointId, request));
    }
}
