package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** One page of the admin list; {@code total} counts every match, ignoring offset and limit. */
public record ItemListResponse(
        @JsonProperty("items") List<AdminItemResponse> items,
        @JsonProperty("total") long total) {}
