package com.edualto.ai.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.edualto.ai.infrastructure.AiGenerationClient;
import com.edualto.ai.infrastructure.DocumentTextExtractor;
import com.edualto.ai.repository.CurriculumImportJobRepository;
import com.edualto.common.exception.BusinessException;
import com.edualto.course.service.CourseStructureService;
import com.edualto.user.domain.User;
import com.edualto.user.repository.UserRepository;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.ObjectMapper;

class CurriculumImportProviderTest {
    @Test
    void checksTheSelectedGeneratorInsteadOfRequiringAGeminiKey() {
        UUID teacher = UUID.randomUUID();
        UUID course = UUID.randomUUID();
        var users = mock(UserRepository.class);
        var instructor = mock(User.class);
        when(users.findById(teacher)).thenReturn(Optional.of(instructor));
        when(instructor.getEmailVerifiedAt()).thenReturn(Instant.now());
        var generator = mock(AiGenerationClient.class);
        var worker = mock(CurriculumImportWorker.class);
        var extractor = mock(DocumentTextExtractor.class);
        var service = new CurriculumImportService(mock(CurriculumImportJobRepository.class),
                mock(CourseStructureService.class), users, extractor, worker, generator,
                new ObjectMapper(), mock(Validator.class), mock(PlatformTransactionManager.class),
                mock(EducationPolicyService.class));
        when(generator.isAvailable()).thenReturn(false, true);

        assertThatThrownBy(() -> service.create(teacher, course, null, null, null, null, null, null))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("AI_NOT_CONFIGURED");
        // Once a provider is available the request must reach profile validation.
        assertThatThrownBy(() -> service.create(teacher, course, null, null, null, null, null, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("cấp học");
        verifyNoInteractions(extractor, worker);
    }
}
