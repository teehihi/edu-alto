package com.edualto.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edualto.ai.config.AiProperties;
import com.edualto.ai.infrastructure.AiGenerationClient;
import com.edualto.analytics.dto.StudentTopicInsightDto;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class StudentTopicAdviceServiceTest {
    private final UUID student = UUID.randomUUID();
    private final ObjectMapper mapper = new ObjectMapper();
    private final StudentLearningAnalyticsService analytics = mock(StudentLearningAnalyticsService.class);
    private final AiGenerationClient generator = mock(AiGenerationClient.class);

    @Test
    void sendsOnlyEightNumericAggregatesAndReusesNoOtherStudentsInput() {
        when(analytics.getTopicInsights(student)).thenReturn(Stream.concat(
                Stream.of(topic(1)), Collections.nCopies(10, topic(4)).stream()).toList());
        when(generator.isAvailable()).thenReturn(true);
        when(generator.generate(anyString(), anyString(), anyString(), eq(650),
                eq(AiGenerationClient.UseCase.INSIGHTS)))
                .thenReturn(new AiGenerationClient.Generation(
                        "{\"advice\":\"Hãy ôn lại Chủ đề 2.\"}", "muse-ember-1.1"));

        var service = service(true);
        assertThat(service.advise(student).generated()).isTrue();
        assertThat(service.advise(student).generated()).isFalse();

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(generator).generate(anyString(), prompt.capture(), anyString(), eq(650),
                eq(AiGenerationClient.UseCase.INSIGHTS));
        assertThat(prompt.getValue()).doesNotContain(student.toString(), "private");
        JsonNode payload = mapper.readTree(prompt.getValue());
        assertThat(payload.size()).isEqualTo(8);
        assertThat(payload.get(0).path("topicNumber").asInt()).isEqualTo(2);
        assertThat(payload.get(7).path("topicNumber").asInt()).isEqualTo(9);
        for (JsonNode item : payload) {
            assertThat(item.propertyNames()).containsExactlyInAnyOrder(
                    "topicNumber", "distinctQuestions", "latestCorrectAnswers",
                    "attempts", "activeDays", "completedLessons", "lessonCount");
            for (JsonNode field : item) assertThat(field.isIntegralNumber()).isTrue();
        }
    }

    @Test
    void disabledProviderAndSparseTopicsNeverTriggerGeneration() {
        when(analytics.getTopicInsights(student)).thenReturn(List.of(topic(4)));
        assertThat(service(true).advise(student).generated()).isFalse();
        when(generator.isAvailable()).thenReturn(true);
        assertThat(service(false).advise(student).generated()).isFalse();
        when(analytics.getTopicInsights(student)).thenReturn(List.of(topic(2)));
        assertThat(service(true).advise(student).generated()).isFalse();
        verify(generator, never()).generate(any(), any(), any(), anyInt(), any());
    }

    @Test
    void unavailableAndMalformedAdviceFallBackWithoutChangingTheEvidence() {
        when(analytics.getTopicInsights(student)).thenReturn(List.of(topic(4)));
        when(generator.isAvailable()).thenReturn(true);
        when(generator.generate(anyString(), anyString(), anyString(), anyInt(), any()))
                .thenThrow(new IllegalStateException("private"))
                .thenReturn(new AiGenerationClient.Generation("{\"advice\":\"private\",\"grade\":1}", "model"));
        for (int attempt = 0; attempt < 2; attempt++) {
            var response = service(true).advise(student);
            assertThat(response.generated()).isFalse();
            assertThat(response.advice()).isNotBlank().doesNotContain("private");
        }
    }

    private StudentTopicAdviceService service(boolean enabled) {
        var properties = new AiProperties(true, "meta", "", "gemini-test", "none", "",
                "https://api.meta.ai/v1", "muse-ember-1.1", "muse-spark-1.3", "muse-spark-1.3",
                enabled, "muse-ember-1.1", 0, 10, 18_000, 40_000, 60, 60, 60);
        return new StudentTopicAdviceService(analytics, properties, generator, mapper);
    }

    private StudentTopicInsightDto topic(int distinct) {
        return new StudentTopicInsightDto(UUID.randomUUID(), "private course", UUID.randomUUID(),
                "private section", 1, distinct - 1, 2, distinct, 1, 2, 3, 4,
                "WEAKNESS", "private label", "private summary");
    }
}
