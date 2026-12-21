package com.edualto.learning.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record VideoCheckpointRequest(
        @NotNull @Min(1) @Max(86400) Integer atSecond,
        @NotBlank @Size(max = 500) String prompt,
        @NotEmpty @Size(min = 2, max = 6) List<@NotBlank @Size(max = 300) String> options,
        @NotNull @Min(0) Integer correctIndex
) {
}
