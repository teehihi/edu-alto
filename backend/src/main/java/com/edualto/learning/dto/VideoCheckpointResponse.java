package com.edualto.learning.dto;

import java.util.List;
import java.util.UUID;

public record VideoCheckpointResponse(
        UUID id,
        int atSecond,
        String prompt,
        List<String> options,
        Integer correctIndex,
        boolean answered,
        boolean answeredCorrect
) {
}
