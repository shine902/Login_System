package com.shine902.entry.dto;

import com.shine902.entry.domain.EntryReason;

public record PublicReasonView(Long id, String name, String description, int sortOrder) {
    public static PublicReasonView of(EntryReason reason) {
        return new PublicReasonView(reason.getId(), reason.getName(), reason.getDescription(), reason.getSortOrder());
    }
}
