package com.mistakemap.geniffy;

import java.util.List;

public record MemoryBriefingResponse(
        String briefing,
        List<MemorySummary> memories
) {
}
