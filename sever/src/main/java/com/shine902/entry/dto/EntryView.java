package com.shine902.entry.dto;

public record EntryView(
        String entryId,
        String name,
        String idCardNo,
        Long reasonId,
        String reasonName,
        String entryTime,
        long entryTimestamp,
        String entryTimeIso,
        String source,
        String createdAt
) {
}
