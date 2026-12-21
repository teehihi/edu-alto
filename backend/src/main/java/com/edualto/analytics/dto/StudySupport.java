package com.edualto.analytics.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

public final class StudySupport {
    private StudySupport() {
    }

    public record Status(String status, String emailStatus, Instant remindedAt, Instant returnedAt,
                         Instant nextAllowedAt, boolean canSend) {
    }

    public record Preview(String subject, String message, String lessonTitle, UUID previewId, Status support) {
    }

    public record Approval(@AssertTrue(message = "Cần duyệt lời nhắc trước khi gửi") boolean approved,
                           @NotNull UUID previewId) {
    }

    public record Suggestion(UUID courseId, String courseTitle, UUID lessonId, String lessonTitle,
                             String actionHref, int completedLessons, int totalLessons,
                             int daysInactive, boolean hasActivity, Instant remindedAt) {
    }

    public record Overview(boolean emailOptOut, Suggestion suggestion) {
    }

    public record EmailPreference(@NotNull Boolean emailOptOut) {
    }
}
