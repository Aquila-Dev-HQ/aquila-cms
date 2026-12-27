package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.items.BindMode;
import dev.aquilacms.cms.records.RawRecord;
import dev.aquilacms.cms.service.RichTextSanitizer;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import jakarta.persistence.EntityManager;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What a converter needs to turn a request value into an entity value. There is one for the whole item, shared by all
 * its fields and by the records inside them. {@code em} resolves ids to entities (a lookup by primary key),
 * and {@code richTextMedia} is a mutable set the rich-text converter adds the library images it finds to, so the caller
 * can record where media is used.
 *
 * @param mode          how strict to be; only the repeater looks at it, because it has values of its own to skip or keep
 * @param unreadRecords the records without a class, or that can't be read, in the item as it is stored now: those of
 *                      its live value first, then those of its pending edit. No other such record may be written.
 *                      Mutable: one without an id is taken out when it is written, so that it passes only once.
 * @param recordIds     a mutable set of the record ids met so far, because an id may occur only once in an item
 */
public record WriteContext(EntityManager em, CmsTypeRegistry types, RichTextSanitizer sanitizer,
        Set<Long> richTextMedia, BindMode mode, List<RawRecord> unreadRecords, Set<String> recordIds) {

    /** For a strict write to an item that holds no unread records. */
    public WriteContext(EntityManager em, CmsTypeRegistry types, RichTextSanitizer sanitizer, Set<Long> richTextMedia) {
        this(em, types, sanitizer, richTextMedia, BindMode.STRICT, List.of(), new HashSet<>());
    }

    /** The same context, except that the images found in rich text go into another set: those of one record. */
    WriteContext withRichTextMedia(Set<Long> media) {
        return new WriteContext(em, types, sanitizer, media, mode, unreadRecords, recordIds);
    }

    /**
     * Whether the value goes in as it is, without asking the converter: the text of an options field, when the mode
     * lets one through that is no longer an option.
     */
    public boolean keepsOption(CmsFieldDescriptor f, Object requestValue) {
        return mode == BindMode.STRICT_EXCEPT_OPTIONS && f.optionsSource() != null
                && requestValue instanceof String s && !s.isBlank();
    }
}
