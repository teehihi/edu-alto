package com.edualto.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectInstructorRequest(
        @NotBlank(message = "Vui lòng nhập lý do từ chối")
        @Size(max = 1000, message = "Lý do từ chối không được vượt quá 1000 ký tự")
        String reason
) {}
