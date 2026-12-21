package com.edualto.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.edualto.ai.config.AiProperties;
import com.edualto.ai.dto.AiChatRequest;
import com.edualto.ai.dto.AiChatResponse;
import com.edualto.ai.infrastructure.AiGenerationClient;
import com.edualto.course.dto.CourseKnowledgePassageDto;
import com.edualto.course.service.CourseKnowledgeService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class AiChatCitationContractTest {
    @Test
    void citationIdsAreResolvedAgainstRetrievedAuthorizedSources() {
        AiProperties properties = new AiProperties(false, "", "gemini-test", "none",
                10, 18_000, 40_000, 60, 60, 40);
        AiGenerationClient ai = mock(AiGenerationClient.class);
        CourseKnowledgeService knowledge = mock(CourseKnowledgeService.class);
        PlatformKnowledgeService platform = mock(PlatformKnowledgeService.class);
        EducationPolicyService policy = mock(EducationPolicyService.class);
        UUID studentId = UUID.randomUUID();
        when(ai.isAvailable()).thenReturn(true);
        when(ai.generate(anyString(), anyString(), anyString(), anyInt()))
                .thenReturn(new AiGenerationClient.Generation(
                        "{\"answer\":\"Theo nguồn\",\"sourceIds\":[\"s1\",\"unknown\",\"s1\"]}",
                        "gemini-test"));
        when(knowledge.retrieve(any(), any(), anyString())).thenReturn(List.of(
                new CourseKnowledgePassageDto("lesson-1", "Bài 1", "/lesson/1", "Nguồn được phép")));
        when(platform.retrieve(anyString())).thenReturn(List.of());
        when(policy.search(anyString())).thenReturn(List.of());

        AiChatService service = new AiChatService(
                properties, ai, knowledge, platform, policy, new ObjectMapper());
        AiChatResponse response = service.chat(studentId, new AiChatRequest("Hỏi bài 1", List.of(), null));

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ai).generate(anyString(), prompt.capture(), anyString(), anyInt());
        assertThat(prompt.getValue()).contains("\"s1\"", "Nguồn được phép")
                .doesNotContain(studentId.toString(), "lesson-1", "/lesson/1");
        assertThat(response.answer()).isEqualTo("Theo nguồn");
        assertThat(response.sources()).singleElement().satisfies(source -> {
            assertThat(source.id()).isEqualTo("lesson-1");
            assertThat(source.url()).isEqualTo("/lesson/1");
        });
    }
}
