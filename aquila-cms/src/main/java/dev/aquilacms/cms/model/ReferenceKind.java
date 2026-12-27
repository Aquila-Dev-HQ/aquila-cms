package dev.aquilacms.cms.model;

/** Why a {@link CmsReference} exists. Field references (a media or link field) are read from the entity itself. */
public enum ReferenceKind {
    /** Found inside a rich-text field's HTML. */
    RICH_TEXT,
    /** Found inside a pending revision's JSON. */
    REVISION,
    /** Found in a record of one of the item's lists of records, which are JSON to the database. */
    RECORD
}
