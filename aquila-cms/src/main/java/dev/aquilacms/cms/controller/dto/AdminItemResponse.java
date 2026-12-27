package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.Map;

/**
 * One item as the admin sees it. From the single GET and the mutations it is the working copy (the live data with
 * any pending revision laid over it); a row of the list carries the live data, with {@code hasPendingRevision} set.
 * {@code publication} is null for a type that cannot be published.
 */
public record AdminItemResponse(
        @JsonProperty("id") long id,
        @JsonProperty("typeApiId") String typeApiId,
        @JsonProperty("title") String title,
        @JsonProperty("data") Map<String, Object> data,
        @JsonProperty("publication") PublicationView publication,
        @JsonProperty("hasPendingRevision") boolean hasPendingRevision,
        @JsonProperty("trashed") boolean trashed,
        @JsonProperty("createdAt") Instant createdAt,
        @JsonProperty("updatedAt") Instant updatedAt) {

    /** {@code status} is {@code DRAFT} or {@code PUBLISHED}. */
    public record PublicationView(
            @JsonProperty("slug") String slug,
            @JsonProperty("status") String status,
            @JsonProperty("publishedAt") Instant publishedAt) {}
}
