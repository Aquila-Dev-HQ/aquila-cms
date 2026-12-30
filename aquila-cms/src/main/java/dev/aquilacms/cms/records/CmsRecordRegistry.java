package dev.aquilacms.cms.records;

import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsTypeDescriptor;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;

/**
 * Every record class of the site, by its record type name: for records what {@code CmsTypeRegistry} is for entities.
 * Built once at startup by {@link RecordScanner}; the descriptions never change.
 *
 * <p>{@code InitializingBean} and {@code DisposableBean} are how a bean asks Spring to be called when it is ready and
 * when the application stops: Spring calls {@link #afterPropertiesSet} and {@link #destroy}. This one uses
 * them to make itself known to Hibernate's side (see {@link RecordRegistries}).
 */
public class CmsRecordRegistry implements InitializingBean, DisposableBean {

    private final Map<String, RecordDescriptor> byName = new LinkedHashMap<>();
    private final Map<Class<?>, RecordDescriptor> byClass = new LinkedHashMap<>();
    // For each X of a List<X> of records: the record type names that list may hold.
    private final Map<Class<?>, List<String>> namesByElementType;
    private final Set<String> unreadableFields = ConcurrentHashMap.newKeySet(); // safe for requests in parallel

    /** Indexes what the scan found, by record type name and by class. */
    public CmsRecordRegistry(RecordScanner.Result scanned) {
        for (RecordDescriptor d : scanned.records()) {
            byName.put(d.name(), d);
            byClass.put(d.recordClass(), d);
        }
        this.namesByElementType = scanned.namesByElementType();
    }

    /** Called by Spring once this bean is built: from here on {@link RecordListType} can find the registry. */
    @Override
    public void afterPropertiesSet() {
        RecordRegistries.add(this);
    }

    /** Called by Spring when the application stops, so that a stopped application's registry is no longer found. */
    @Override
    public void destroy() {
        RecordRegistries.remove(this);
    }

    /** The record class with this record type name, or empty if the site has none. */
    public Optional<RecordDescriptor> find(String name) {
        return Optional.ofNullable(byName.get(name));
    }

    /** For a name the CMS itself holds; use {@link #find} for one that comes from a request or the database. */
    public RecordDescriptor get(String name) {
        return find(name).orElseThrow(() -> new IllegalArgumentException("unknown record type '" + name + "'"));
    }

    /**
     * The descriptor of exactly this class. A subclass doesn't count: stored under its parent's name, a record would
     * lose the fields the subclass adds.
     */
    public RecordDescriptor forClass(Class<?> c) {
        RecordDescriptor d = byClass.get(c);
        if (d == null) {
            throw new IllegalArgumentException(c.getName() + " is not one of the site's record classes");
        }
        return d;
    }

    /** The record classes a repeater field may hold, sorted by name. */
    public List<RecordDescriptor> of(CmsFieldDescriptor repeater) {
        return repeater.records().stream().map(this::get).toList();
    }

    /** Every record class that can occur in an item of this type, also inside other records, each once. */
    public Collection<RecordDescriptor> reachableFrom(CmsTypeDescriptor type) {
        Map<String, RecordDescriptor> found = new LinkedHashMap<>();
        Deque<CmsFieldDescriptor> toFollow = new ArrayDeque<>(type.fields());
        while (!toFollow.isEmpty()) {
            for (RecordDescriptor d : of(toFollow.remove())) {
                // Only follow a class the first time, because a record class may contain itself.
                if (found.putIfAbsent(d.name(), d) == null) {
                    toFollow.addAll(d.fields());
                }
            }
        }
        return List.copyOf(found.values());
    }

    /** The names a {@code List<elementType>} may hold. {@code where} is the field asking, for the message. */
    public List<String> namesFor(String where, Class<?> elementType) {
        List<String> names = namesByElementType.get(elementType);
        if (names == null) {
            throw new IllegalStateException(where + ": the scan for record classes did not see "
                    + elementType.getName());
        }
        return names;
    }

    /**
     * Whether this is the first time a stored value turns out not to fit this field ({@code Class.field}), so that it is
     * logged once and not at every load. Kept here because the application has one registry but a codec per list.
     */
    boolean isFirstUnreadable(String field) {
        return unreadableFields.add(field);
    }

    /** Whether some list of records in this application is a {@code List<elementType>}. */
    boolean knows(Class<?> elementType) {
        return namesByElementType.containsKey(elementType);
    }
}
