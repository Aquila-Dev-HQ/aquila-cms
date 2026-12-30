package dev.aquilacms.cms.controller.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * A content type as the admin app needs it to build lists and forms: what the descriptor knows, with the labels
 * already looked up in the site's messages file. Every property is named with {@code @JsonProperty} so a host's global
 * Jackson naming strategy (snake_case, say) cannot rename the CMS contract.
 *
 * @param titleFieldKey the key of the field whose value serves as an item's title
 * @param publicApi     whether the public API serves the type
 * @param records every record class that can occur in an item, also inside other records, by record type name; empty
 *                for a type without repeater fields. By name and not nested, because a record class may contain itself.
 */
public record AdminTypeView(
        @JsonProperty("apiId") String apiId,
        @JsonProperty("name") String name,
        @JsonProperty("plural") String plural,
        @JsonProperty("description") String description,
        @JsonProperty("titleFieldKey") String titleFieldKey,
        @JsonProperty("publishable") boolean publishable,
        @JsonProperty("softDeletable") boolean softDeletable,
        @JsonProperty("publicApi") boolean publicApi,
        @JsonProperty("defaultSort") String defaultSort,
        @JsonProperty("fields") List<FieldView> fields,
        @JsonProperty("sections") List<SectionView> sections,
        @JsonProperty("records") Map<String, RecordView> records) {

    /**
     * One field. {@code options} depends on {@code type} (select values, text length, number bounds, link target,
     * a repeater's record types).
     */
    public record FieldView(
            @JsonProperty("key") String key,
            @JsonProperty("label") String label,
            @JsonProperty("help") String help,
            @JsonProperty("type") String type,
            @JsonProperty("required") boolean required,
            @JsonProperty("listed") boolean listed,
            @JsonProperty("searchable") boolean searchable,
            @JsonProperty("filterable") boolean filterable,
            @JsonProperty("options") Map<String, Object> options) {}

    /** A record class, its fields described like an entity's. */
    public record RecordView(
            @JsonProperty("name") String name,
            @JsonProperty("label") String label,
            @JsonProperty("fields") List<FieldView> fields) {}

    /** A group of fields in the form; {@code label} is null for the type's own group. */
    public record SectionView(
            @JsonProperty("label") String label,
            @JsonProperty("keys") List<String> keys) {}
}
