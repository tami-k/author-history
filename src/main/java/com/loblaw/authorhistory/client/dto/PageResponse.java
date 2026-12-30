package com.loblaw.authorhistory.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** The envelope HackerRank wraps around every response. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PageResponse<T>(
        int page,
        @JsonProperty("per_page") int perPage,
        int total,
        @JsonProperty("total_pages") int totalPages,
        List<T> data) {
}
