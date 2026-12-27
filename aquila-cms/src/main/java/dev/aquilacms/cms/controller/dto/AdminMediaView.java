package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A media item as the admin API shows it: the public fields plus the original filename and size, which the
 * admin library needs and public entry data must not expose. {@code url} is absolute when a public base URL is set.
 */
public record AdminMediaView(
        @JsonProperty("id") long id,
        @JsonProperty("url") String url,
        @JsonProperty("altText") String altText,
        @JsonProperty("width") Integer width,
        @JsonProperty("height") Integer height,
        @JsonProperty("mimeType") String mimeType,
        @JsonProperty("filename") String filename,
        @JsonProperty("sizeBytes") long sizeBytes) {}
