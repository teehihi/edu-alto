package com.edualto.analytics.dto;

import java.time.Instant;
import java.util.UUID;

public record InstructorAtRiskStudentDto(
        UUID studentId,
        String studentName,
        String studentEmail,
        UUID courseId,
        String courseTitle,
        String statusBadge,
        String primaryFactorLabel,
        int daysSinceLastActivity,
        Instant enrolledAt,
        StudySupport.Status support
) {
}
