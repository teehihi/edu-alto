package com.edualto.analytics.service;

import com.edualto.ai.config.AiProperties;
import com.edualto.ai.infrastructure.AiGenerationClient;
import com.edualto.analytics.dto.StudentTopicAdviceResponse;
import com.edualto.analytics.dto.StudentTopicInsightDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class StudentTopicAdviceService {
    private static final String RESPONSE_SCHEMA = """
            {"type":"object","properties":{"advice":{"type":"string","maxLength":1000}},
             "required":["advice"],"additionalProperties":false}
            """;
    private static final String INSTRUCTION = """
            Give one or two short practical study suggestions in Vietnamese for an EduAlto learner.
            Reference only the supplied topic numbers, written as "Chủ đề 1", "Chủ đề 2", etc.
            Use the latest correct answers per distinct question. With fewer than three distinct
            questions suggest collecting evidence only. Attempts, activity and progress give context.
            Do not infer mastery from time or activity. Never provide a score, change an assessment,
            invent names, identify anyone, output links or ask for personal information.
            Return only JSON matching the supplied schema.
            """;
    private final StudentLearningAnalyticsService analytics;
    private final AiProperties properties;
    private final AiGenerationClient generator;
    private final ObjectMapper mapper;
    private final Map<UUID, Instant> lastRequests = new ConcurrentHashMap<>();

    public StudentTopicAdviceService(StudentLearningAnalyticsService analytics, AiProperties properties,
            AiGenerationClient generator, ObjectMapper mapper) {
        this.analytics = analytics;
        this.properties = properties;
        this.generator = generator;
        this.mapper = mapper;
    }

    public boolean isAvailable() {
        return properties.insightsEnabled() && generator.isAvailable();
    }

    public StudentTopicAdviceResponse advise(UUID studentId) {
        List<StudentTopicInsightDto> topics = analytics.getTopicInsights(studentId);
        var evidence = aggregate(topics);
        var fallback = new StudentTopicAdviceResponse(
                "Ưu tiên ôn lại các câu sai và thử một câu hỏi mới sau mỗi bài. "
                        + "Chủ đề có ít hơn ba câu hỏi khác nhau cần thêm dữ liệu.", false);
        if (!isAvailable() || evidence.isEmpty() || !claim(studentId)) return fallback;

        try {
            var generation = generator.generate(INSTRUCTION, mapper.writeValueAsString(evidence),
                    RESPONSE_SCHEMA, 650, AiGenerationClient.UseCase.INSIGHTS);
            JsonNode result = mapper.readTree(generation.text());
            if (!result.isObject() || result.size() != 1 || !result.path("advice").isString()) return fallback;
            String advice = result.path("advice").asString().strip();
            if (advice.isBlank() || advice.length() > 1000) return fallback;
            return new StudentTopicAdviceResponse(advice, true);
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private boolean claim(UUID studentId) {
        Instant now = Instant.now();
        lastRequests.values().removeIf(last -> last.isBefore(now.minusSeconds(60)));
        return lastRequests.putIfAbsent(studentId, now) == null;
    }

    // Preserve the UI ordinal. Course/section IDs, titles, student identity, activity records,
    // submitted text and quiz content never leave this service.
    private List<Map<String, Number>> aggregate(List<StudentTopicInsightDto> topics) {
        List<Map<String, Number>> result = new ArrayList<>();
        for (int i = 0; i < topics.size() && result.size() < 8; i++) {
            StudentTopicInsightDto topic = topics.get(i);
            if (topic.distinctQuestions() < 3) continue;
            result.add(Map.of(
                    "topicNumber", i + 1,
                    "latestCorrectAnswers", topic.latestCorrectAnswers(),
                    "distinctQuestions", topic.distinctQuestions(),
                    "attempts", topic.attempts(),
                    "activeDays", topic.activeDays(),
                    "completedLessons", topic.completedLessons(),
                    "lessonCount", topic.lessonCount()));
        }
        return result;
    }
}
