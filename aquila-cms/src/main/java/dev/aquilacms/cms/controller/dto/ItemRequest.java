package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/**
 * The body of a create or update: the form as a map keyed by field name, plus an optional slug (ignored for a type
 * without a publication). The map holds whatever was sent; the engine validates it, not this record.
 */
public record ItemRequest(@JsonProperty("slug") String slug, @JsonProperty("data") Map<String, Object> data) {}
