package com.edualto.learning.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record VideoCheckpointAnswerRequest(@NotNull @Min(0) Integer selectedIndex) {
}
