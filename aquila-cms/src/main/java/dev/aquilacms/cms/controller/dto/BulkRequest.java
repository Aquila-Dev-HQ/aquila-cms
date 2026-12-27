package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** A list action for several items: {@code publish}, {@code delete}, {@code restore} or {@code deletePermanently}. */
public record BulkRequest(
        @JsonProperty("action") String action,
        @JsonProperty("ids") List<Long> ids) {}
