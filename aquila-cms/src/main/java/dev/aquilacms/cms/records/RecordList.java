package dev.aquilacms.cms.records;

import java.util.ArrayList;
import java.util.List;

/**
 * The list an entity (or a record with a list inside) gets when it is read from the database: an ordinary list of the
 * records that could be read, plus, out of sight of code that walks it, the {@link RawRecord}s that could not.
 * {@link RecordCodec#encode} puts those back in their places.
 *
 * <p>Each unread record remembers its place in the whole list, counting the unread ones too, and gets that place again
 * whatever code does to the others, or the end if the list has become shorter. An unchanged list is thus written in its
 * original order. They stay even when code clears the list. Only replacing the list with another one drops them.
 */
public class RecordList<T> extends ArrayList<T> {

    /** An unread record and its place in the whole stored list, counting the unread ones before it. */
    private record Placed(int position, RawRecord record) {
    }

    private final List<Placed> unread = new ArrayList<>();

    /** Adds an unread record after everything added so far, so a list is built by adding its entries in order. */
    public void addUnread(RawRecord record) {
        unread.add(new Placed(size() + unread.size(), record));
    }

    /** The records that could not be read, in order. */
    public List<RawRecord> unread() {
        return unread.stream().map(Placed::record).toList();
    }

    /**
     * Everything that is stored for this list, in order: its records, with a {@link RawRecord} wherever one belongs. A
     * list that isn't a {@code RecordList} (one a site made itself) has no unread records; null counts as empty.
     */
    public static List<Object> withUnread(List<?> records) {
        List<Object> all = records == null ? new ArrayList<>() : new ArrayList<>(records);
        if (records instanceof RecordList<?> list) {
            // From first to last, so that each one's place already counts those before it.
            for (Placed p : list.unread) {
                all.add(Math.min(p.position(), all.size()), p.record());
            }
        }
        return all;
    }
}
