package com.edualto.analytics.dto;

import java.util.UUID;

/**
 * Deterministic topic evidence derived from answer facts and lesson completion.
 * This is a learning aid, not an official grade or an AI-generated ability score.
 */
public record StudentTopicInsightDto(
        UUID courseId,
        String courseTitle,
        UUID sectionId,
        String topic,
        long correctAnswers,
        long incorrectAnswers,
        int attempts,
        long distinctQuestions,
        long latestCorrectAnswers,
        long activeDays,
        long completedLessons,
        long lessonCount,
        String status,
        String statusLabel,
        String evidenceSummary
) {
}
