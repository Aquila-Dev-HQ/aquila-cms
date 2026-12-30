package dev.aquilacms.cms.content;

/** The kinds of form field and JSON value the CMS knows. {@link #INFER} defers to the Java type. */
public enum CmsFieldType {
    /** Only an annotation default: the CMS works the type out from the field's Java type and JPA mapping. */
    INFER(null),
    /** A one-line {@code String}; what a {@code String} field is unless its {@link CmsField} says otherwise. */
    TEXT("text"),
    /** A {@code String} edited as plain text over several lines. */
    LONG_TEXT("longText"),
    /** A {@code String} of HTML, sanitised before it is stored. */
    RICH_TEXT("richText"),
    /** An {@code Integer}, {@code Long}, {@code Double} or {@code BigDecimal}. */
    NUMBER("number"),
    BOOLEAN("boolean"),
    /** A {@code LocalDate}: a day without a time. */
    DATE("date"),
    /** An {@code Instant}: a moment in time. */
    DATE_TIME("dateTime"),
    /** One choice from a fixed list: a Java enum, or a {@code String} with {@link CmsField#options()}. */
    SELECT("select"),
    /** A {@code List<String>} of free words. */
    TAGS("tags"),
    /** One file from the media library. */
    MEDIA("media"),
    /** Several media files, in order (a gallery). */
    MEDIA_LIST("mediaList"),
    /** A reference to one item of another content type. */
    LINK("link"),
    /** References to several items of another content type. */
    LINKS("links"),
    /** A {@link CmsRecords} list: records that each have fields of their own. */
    REPEATER("repeater");

    private final String jsonName;

    CmsFieldType(String jsonName) {
        this.jsonName = jsonName;
    }

    /** The name used in the admin and client JSON; {@code null} for {@link #INFER}, which is never serialised. */
    public String jsonName() {
        return jsonName;
    }
}
