package dev.aquilacms.cms.content;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Base class for every record: one entry of a {@link CmsRecords} list. A record class is to {@code RecordModel} what an
 * entity is to {@code Model}, but it is not an entity: it has no table, and its {@link CmsField} values are stored
 * inside the item that holds the list, as JSON in one column.
 *
 * <p>A record class needs a public constructor without arguments (Java supplies one if you write none) and a getter and
 * setter for each {@code @CmsField}. Every field is a {@code @CmsField}, or {@code transient} if it is not to be stored.
 */
public abstract class RecordModel {

    // A record id is 12 random characters out of these 36.
    private static final String ID_CHARACTERS = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final int ID_LENGTH = 12;

    private String recordId;
    private Map<String, Object> storedRefs;

    /** Gives a new record its id. A record read from the database has it replaced by the stored one. */
    protected RecordModel() {
        this.recordId = newId();
    }

    /**
     * Identifies this record within its item, so other data can refer to it. A new record has its id from the start
     * (nothing is assigned at save time, unlike an entity's id), and it never changes afterwards. The method is final, so
     * that a record field named {@code recordId} can't take its place.
     */
    public final String getRecordId() {
        return recordId;
    }

    // The rest is only for RecordCodec, which gives a record read from the database what was stored with it. That class
    // is in another package, so it calls these through reflection; making them public would invite sites to change ids.
    void setRecordId(String recordId) {
        this.recordId = recordId;
    }

    // The stored "_refs": the media and items this record was found to refer to when it was last written, for the time
    // its class may be gone. Null for a new record.
    Map<String, Object> getStoredRefs() {
        return storedRefs;
    }

    void setStoredRefs(Map<String, Object> storedRefs) {
        this.storedRefs = storedRefs;
    }

    /** A random id of {@code ID_LENGTH} lower-case letters and digits. */
    private static String newId() {
        StringBuilder id = new StringBuilder(ID_LENGTH);
        for (int i = 0; i < ID_LENGTH; i++) {
            id.append(ID_CHARACTERS.charAt(ThreadLocalRandom.current().nextInt(ID_CHARACTERS.length())));
        }
        return id.toString();
    }
}
