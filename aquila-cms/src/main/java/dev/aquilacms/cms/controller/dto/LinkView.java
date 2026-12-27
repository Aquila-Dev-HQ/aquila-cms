package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** A linked item as shown in item data. {@code slug} is only set when the target is publishable. */
public record LinkView(
        @JsonProperty("id") long id,
        @JsonProperty("title") String title,
        @JsonProperty("slug") String slug) {}
