package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** One page of published entries; {@code total} counts all matches, before paging. */
public record EntryPage(@JsonProperty("items") List<PublicEntry> items, @JsonProperty("total") long total) {}
