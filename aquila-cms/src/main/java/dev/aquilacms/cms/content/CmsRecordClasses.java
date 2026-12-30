package dev.aquilacms.cms.content;

import java.util.List;

/**
 * Record classes the CMS would not find by itself, because they are outside the application's packages. A module ships
 * its own this way, as a bean in its auto-configuration:
 *
 * <pre>{@code
 * @Bean
 * public CmsRecordClasses shopRecordClasses() {
 *     return CmsRecordClasses.of(PriceSection.class, OfferSection.class);
 * }
 * }</pre>
 *
 * There may be several such beans; the CMS adds them up.
 */
public final class CmsRecordClasses {

    private final List<Class<? extends RecordModel>> classes;

    private CmsRecordClasses(List<Class<? extends RecordModel>> classes) {
        this.classes = classes;
    }

    /** Lists the given record classes; the only way to make one, since the constructor is private. */
    // @SafeVarargs: a "Class<...>..." parameter is a generic array, which Java warns about at every call without this.
    @SafeVarargs
    public static CmsRecordClasses of(Class<? extends RecordModel>... classes) {
        return new CmsRecordClasses(List.of(classes));
    }

    /** The listed classes, in the order given; the list cannot be changed. */
    public List<Class<? extends RecordModel>> classes() {
        return classes;
    }
}
