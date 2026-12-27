package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
/** A media item as shown in entry data; {@code url} is absolute when a public base URL is configured. */
public record MediaView(
        @JsonProperty("id") long id,
        @JsonProperty("url") String url,
        @JsonProperty("altText") String altText,
        @JsonProperty("width") Integer width,
        @JsonProperty("height") Integer height,
        @JsonProperty("mimeType") String mimeType) {}
