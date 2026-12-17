package com.mistakemap.geniffy;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

public final class GeniffyDtos {

    private GeniffyDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AddMemoryRequest(
            String text,
            String title,
            @JsonProperty("said_at") String saidAt,
            @JsonProperty("external_id") String externalId,
            Map<String, String> labels
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SourceResponse(Source source) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Source(
            String id,
            String kind,
            String title,
            String status,
            @JsonProperty("external_id") String externalId
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BriefingRequest(
            String cue,
            String project,
            @JsonProperty("budget_chars") Integer budgetChars
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BriefingResponse(
            String briefing,
            List<GeniffyMemory> memories,
            Integer cursor
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GeniffyMemory(
            long id,
            String text,
            String kind,
            String status
    ) {
    }
}
