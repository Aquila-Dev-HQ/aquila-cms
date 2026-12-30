package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.records.CmsRecordRegistry;
import dev.aquilacms.cms.records.RawRecord;
import dev.aquilacms.cms.records.RecordCodec;
import dev.aquilacms.cms.records.RecordList;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.beans.factory.ObjectFactory;

/**
 * Finds the media and items that records refer to. The database can't tell: to it a list of records is one text column,
 * without foreign keys.
 *
 * <p>Each record also carries a note of them, {@code "_refs": {"media": [12], "items": [["author", 3]]}}, made while its
 * class is still there. When the class has gone, nothing else says which of the record's values are ids.
 */
class RecordReferences {

    // The two keys of a _refs note.
    private static final String MEDIA = "media";
    private static final String ITEMS = "items";

    // Fetches the converters when first asked: the repeater converter that owns this is itself one of them.
    private final ObjectFactory<FieldConverters> converters;
    private final CmsRecordRegistry records;

    RecordReferences(ObjectFactory<FieldConverters> converters, CmsRecordRegistry records) {
        this.converters = converters;
        this.records = records;
    }

    /**
     * What the records in the list refer to, at any depth; for an unread one, what its {@code _refs} say. Images in the
     * rich text of a readable record are not among them: as everywhere, those are reported through
     * {@link WriteContext#richTextMedia()}.
     */
    Set<TargetRef> in(List<?> list, CmsTypeRegistry types) {
        Set<TargetRef> out = new LinkedHashSet<>(); // in the order found, so that an unchanged list gives equal _refs
        for (Object record : RecordList.withUnread(list)) {
            out.addAll(record instanceof RawRecord unread ? fromNote(unread.refs()) : of((RecordModel) record, types));
        }
        return out;
    }

    /** Writes the record's {@code _refs}, replacing the old ones. {@code richTextMedia}: the images in its rich text. */
    void note(RecordModel record, Set<Long> richTextMedia, CmsTypeRegistry types) {
        Set<TargetRef> targets = of(record, types);
        richTextMedia.forEach(id -> targets.add(new TargetRef(TargetRef.MEDIA, id)));
        RecordCodec.setRefs(record, toNote(targets));
    }

    /**
     * What one readable record refers to through its media and link fields, and through the lists of records inside it.
     * The result is a new, mutable set.
     */
    private Set<TargetRef> of(RecordModel record, CmsTypeRegistry types) {
        Set<TargetRef> out = new LinkedHashSet<>();
        BeanWrapper bean = PropertyAccessorFactory.forBeanPropertyAccess(record);
        for (CmsFieldDescriptor f : records.forClass(record.getClass()).fields()) {
            Object value = bean.getPropertyValue(f.name());
            switch (f.type()) {
                // A record holds ids here, and the converters for these kinds expect the entities.
                case MEDIA, LINK -> add(value, f, types, out);
                case MEDIA_LIST, LINKS -> {
                    if (value != null) {
                        ((List<?>) value).forEach(ref -> add(ref, f, types, out));
                    }
                }
                // A list inside the record comes back to in() this way.
                default -> out.addAll(converters.getObject().get(f.type()).references(value, f, types));
            }
        }
        return out;
    }

    /** Adds the target of one {@link MediaRef} or {@link LinkRef}; anything else, null included, is passed over. */
    private static void add(Object ref, CmsFieldDescriptor f, CmsTypeRegistry types, Set<TargetRef> out) {
        if (ref instanceof MediaRef media) {
            out.add(new TargetRef(TargetRef.MEDIA, media.id()));
        } else if (ref instanceof LinkRef<?> link) {
            out.add(new TargetRef(types.forClass(f.linkTarget()).orElseThrow().apiId(), link.id()));
        }
    }

    /** Null when there is nothing to note, and the record is then stored without {@code _refs}. */
    private static Map<String, Object> toNote(Set<TargetRef> targets) {
        List<Object> media = new ArrayList<>();
        List<Object> items = new ArrayList<>();
        for (TargetRef t : targets) {
            if (t.targetType().equals(TargetRef.MEDIA)) {
                media.add(t.targetId());
            } else {
                items.add(List.of(t.targetType(), t.targetId()));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (!media.isEmpty()) {
            out.put(MEDIA, media);
        }
        if (!items.isEmpty()) {
            out.put(ITEMS, items);
        }
        return out.isEmpty() ? null : out;
    }

    /** What doesn't have the right shape is passed over: a stored value must never stop an item from being saved. */
    private static Set<TargetRef> fromNote(Map<?, ?> note) {
        Set<TargetRef> out = new LinkedHashSet<>();
        if (note.get(MEDIA) instanceof List<?> media) {
            for (Object id : media) {
                if (id instanceof Number n) {
                    out.add(new TargetRef(TargetRef.MEDIA, n.longValue()));
                }
            }
        }
        if (note.get(ITEMS) instanceof List<?> items) {
            for (Object item : items) {
                if (item instanceof List<?> pair && pair.size() == 2 && pair.get(0) instanceof String type
                        && pair.get(1) instanceof Number id) {
                    out.add(new TargetRef(type, id.longValue()));
                }
            }
        }
        return out;
    }
}
