package com.edualto.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.edualto.analytics.dto.StudentTopicInsightDto;
import com.edualto.analytics.repository.StudentLearningAnalyticsRepository.TopicEvidenceRow;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StudentTopicInsightTest {
    private final StudentLearningAnalyticsService service = new StudentLearningAnalyticsService(
            null,
            null,
            Clock.systemUTC());

    @Test
    void repeatedAttemptsOnOneQuestionRemainInsufficient() {
        List<StudentTopicInsightDto> insights = service.buildTopicInsights(List.of(new TopicEvidenceRow(
                UUID.randomUUID(), "Course", UUID.randomUUID(), "Section", 8, 2, 10, 1, 1, 4, 2, 3)));

        assertThat(insights).singleElement().satisfies(insight -> {
            assertThat(insight.status()).isEqualTo("INSUFFICIENT_DATA");
            assertThat(insight.statusLabel()).isEqualTo("Chưa đủ dữ liệu");
            assertThat(insight.distinctQuestions()).isEqualTo(1);
        });
    }

    @Test
    void repeatedEasyQuestionsAndWatchActivityDoNotCreateStrength() {
        var insights = service.buildTopicInsights(List.of(
                new TopicEvidenceRow(UUID.randomUUID(), "Course", UUID.randomUUID(), "Topic",
                        200, 3, 200, 4, 1, 100, 4, 4)));
        assertThat(insights.getFirst().status()).isEqualTo("WEAKNESS");
    }

    @Test
    void strengthsAndWeaknessesUseAnswerFactsAndKeepCompletionAsContext() {
        List<StudentTopicInsightDto> insights = service.buildTopicInsights(List.of(
                new TopicEvidenceRow(UUID.randomUUID(), "Course", UUID.randomUUID(), "Strong", 8, 1, 2, 4, 4, 2, 3, 4),
                new TopicEvidenceRow(UUID.randomUUID(), "Course", UUID.randomUUID(), "Weak", 1, 4, 3, 5, 1, 2, 1, 4)));

        assertThat(insights).extracting(StudentTopicInsightDto::status)
                .containsExactly("STRENGTH", "WEAKNESS");
        assertThat(insights.getFirst().evidenceSummary())
                .contains("Đúng 8/9 lượt trả lời")
                .contains("hoàn thành 3/4 bài");
    }
}
