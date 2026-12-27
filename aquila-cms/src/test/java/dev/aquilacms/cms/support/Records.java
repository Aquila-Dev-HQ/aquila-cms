package dev.aquilacms.cms.support;

import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.records.CmsRecordRegistry;
import dev.aquilacms.cms.records.RecordScanner;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.EntityRegistry;
import java.util.List;
import java.util.Map;

/** Record registries for unit tests, which have no packages to scan: the classes are given instead. */
public final class Records {

    private Records() {
    }

    /** For types without a list of records. */
    public static CmsRecordRegistry none() {
        return new CmsRecordRegistry(new RecordScanner.Result(List.of(), Map.of()));
    }

    /** The registry for these entities; {@code recordClasses} are the subclasses of their record bases. */
    @SafeVarargs
    public static CmsRecordRegistry of(EntityRegistry entities, Class<? extends RecordModel>... recordClasses) {
        return new CmsRecordRegistry(RecordScanner.scan(RecordScanner.elementTypes(entities.entityClasses()),
                List.of(recordClasses), base -> List.of(), CmsTypeRegistry.linkTargets(entities), c -> List.of()));
    }

    /** A registry in which a list may be of each of these classes. */
    @SafeVarargs
    public static CmsRecordRegistry of(Class<? extends RecordModel>... elementTypes) {
        Map<String, Class<?>> lists = new java.util.LinkedHashMap<>();
        for (Class<?> c : elementTypes) {
            lists.put(c.getSimpleName(), c);
        }
        return new CmsRecordRegistry(RecordScanner.scan(lists, List.of(), base -> List.of(), c -> null, c -> List.of()));
    }
}
