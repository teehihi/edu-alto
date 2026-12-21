package com.edualto.quiz.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record QuizResponse(
        UUID id,
        UUID lessonId,
        String lessonTitle,
        BigDecimal passingScore,
        int questionCount,
        int questionsPerAttempt,
        int durationMinutes,
        Instant dueAt,
        List<Question> questions
) {
    public record Question(UUID id, String prompt, int position, List<Option> options) { }
    public record Option(UUID id, String label, int position) { }
}
