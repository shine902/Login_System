package com.shine902.entry.dto;

import com.shine902.entry.domain.EntryReason;

import java.time.LocalDateTime;

public record ReasonView(
        Long id,
        String name,
        String description,
        int sortOrder,
        boolean enabled,
        String createdBy,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ReasonView of(EntryReason reason) {
        return new ReasonView(
                reason.getId(),
                reason.getName(),
                reason.getDescription(),
                reason.getSortOrder(),
                reason.isEnabled(),
                reason.getCreatedBy(),
                reason.getCreatedAt(),
                reason.getUpdatedAt()
        );
    }
}
