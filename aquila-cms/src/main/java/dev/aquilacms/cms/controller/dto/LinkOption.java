package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** One entry of a link picker: the id to store and the title to show. */
public record LinkOption(
        @JsonProperty("id") long id,
        @JsonProperty("title") String title) {}
