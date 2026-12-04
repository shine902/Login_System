package com.shine902.entry.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReasonRequest(
        @NotBlank(message = "事由名称不能为空")
        @Size(max = 50, message = "事由名称不能超过 50 个字符")
        String name,

        @Size(max = 200, message = "事由说明不能超过 200 个字符")
        String description,

        Integer sortOrder,
        Boolean enabled
) {
}
