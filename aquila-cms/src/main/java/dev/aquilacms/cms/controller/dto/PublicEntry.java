package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.Map;

/**
 * An item as the public API shows it; {@code data} is keyed by the entity's field names. {@code slug} and
 * {@code publishedAt} are null for a type that is not {@code Publishable}.
 */
public record PublicEntry(
        @JsonProperty("id") long id,
        @JsonProperty("slug") String slug,
        @JsonProperty("publishedAt") Instant publishedAt,
        @JsonProperty("updatedAt") Instant updatedAt,
        @JsonProperty("data") Map<String, Object> data) {}
