package com.shine902.entry.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EntryCreateRequest(
        @NotBlank(message = "姓名不能为空")
        @Size(min = 1, max = 30, message = "姓名长度需在 1-30 个字符之间")
        String name,

        @NotBlank(message = "身份证号不能为空")
        String idCardNo,

        String entryTime,
        Long entryTimestamp,
        String entryTimeIso,
        String source,
        Long reasonId,
        String reasonName
) {
}
