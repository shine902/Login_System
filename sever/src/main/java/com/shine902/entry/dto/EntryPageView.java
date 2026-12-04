package com.shine902.entry.dto;

import java.util.List;

public record EntryPageView(
        List<EntryView> items,
        long total,
        int page,
        int pageSize,
        EntrySummary summary
) {
}
