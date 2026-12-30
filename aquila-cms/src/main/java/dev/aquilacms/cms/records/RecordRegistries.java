package dev.aquilacms.cms.records;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Where {@link RecordListType} finds the {@link CmsRecordRegistry}. Hibernate creates that type, so Spring can't inject
 * the registry into it; instead the registry bean puts itself here when it is ready. It is a static field, which one
 * JVM shares, so an object that Spring didn't make can reach it.
 *
 * <p>It holds a list because a JVM can run several applications at once, as tests do: each asks for the registry that
 * knows its own classes.
 */
final class RecordRegistries {

    private static final List<CmsRecordRegistry> RUNNING = new CopyOnWriteArrayList<>();

    private RecordRegistries() {
    }

    /** Called by a registry bean once Spring has built it. */
    static void add(CmsRecordRegistry registry) {
        RUNNING.add(registry);
    }

    /** Called by a registry bean when its application stops. */
    static void remove(CmsRecordRegistry registry) {
        RUNNING.remove(registry);
    }

    /** The registry of the application with a {@code List<elementType>} of records; the newest if there are several. */
    static CmsRecordRegistry knowing(Class<?> elementType) {
        for (CmsRecordRegistry registry : RUNNING.reversed()) {
            if (registry.knows(elementType)) {
                return registry;
            }
        }
        throw new IllegalStateException("A list of " + elementType.getName() + " was read or written before the CMS had "
                + "looked up the site's record classes, which it does while the application starts. Code that uses "
                + "such an item at startup must run later, for example in an ApplicationRunner. If it was not at "
                + "startup: the CMS must be switched on in this application, because it is what looks them up");
    }
}
