package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * A content type's public schema. Field ids are internal and deliberately left out; {@code type} is the JSON name.
 * {@code records} describes the record classes of the repeater fields, by record type name (empty without any).
 */
public record PublicType(
        @JsonProperty("apiId") String apiId,
        @JsonProperty("name") String name,
        @JsonProperty("description") String description,
        @JsonProperty("titleFieldKey") String titleFieldKey,
        @JsonProperty("fields") List<PublicField> fields,
        @JsonProperty("records") Map<String, PublicRecord> records) {

    /** One field of the schema. {@code options} is as in the admin's description, without the text length limit. */
    public record PublicField(
            @JsonProperty("key") String key,
            @JsonProperty("label") String label,
            @JsonProperty("type") String type,
            @JsonProperty("required") boolean required,
            @JsonProperty("options") Map<String, Object> options) {}

    /** A record class as the public API shows it: only the fields its records carry there. */
    public record PublicRecord(
            @JsonProperty("name") String name,
            @JsonProperty("label") String label,
            @JsonProperty("fields") List<PublicField> fields) {}
}
