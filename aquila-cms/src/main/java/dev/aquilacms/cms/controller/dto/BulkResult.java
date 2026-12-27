package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** What a bulk action did, per item: the ids that worked, and each failure with the reason shown to the editor. */
public record BulkResult(
        @JsonProperty("succeeded") List<Long> succeeded,
        @JsonProperty("failed") List<Failure> failed) {

    /** {@code title} is null when the item does not exist. */
    public record Failure(
            @JsonProperty("id") long id,
            @JsonProperty("title") String title,
            @JsonProperty("error") String error) {}
}
