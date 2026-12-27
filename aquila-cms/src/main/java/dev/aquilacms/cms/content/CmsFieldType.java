package dev.aquilacms.cms.content;

/** The kinds of form field and JSON value the CMS knows. {@link #INFER} defers to the Java type. */
public enum CmsFieldType {
    INFER(null),
    TEXT("text"),
    LONG_TEXT("longText"),
    RICH_TEXT("richText"),
    NUMBER("number"),
    BOOLEAN("boolean"),
    DATE("date"),
    DATE_TIME("dateTime"),
    SELECT("select"),
    TAGS("tags"),
    MEDIA("media"),
    MEDIA_LIST("mediaList"),
    LINK("link"),
    LINKS("links"),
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
