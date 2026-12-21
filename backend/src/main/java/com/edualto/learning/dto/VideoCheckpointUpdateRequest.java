package com.edualto.learning.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record VideoCheckpointUpdateRequest(
        @NotNull @Size(max = 100) List<@NotNull @Valid VideoCheckpointRequest> checkpoints
) {
}
