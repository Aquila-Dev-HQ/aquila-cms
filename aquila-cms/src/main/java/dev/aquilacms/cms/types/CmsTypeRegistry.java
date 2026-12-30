package dev.aquilacms.cms.types;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.cms.records.CmsRecordRegistry;
import dev.aquilacms.cms.service.CmsNotFoundException;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.EntityRegistry;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;

/**
 * The list of content types the CMS manages, built once at startup (a singleton bean, so Spring builds it before
 * serving anything and a bad entity stops the app).
 *
 * <p>It starts from {@link EntityRegistry#entityClasses()}, every entity Hibernate actually mapped (from its
 * metamodel), {@code Model} or not, so a {@code @CmsType} entity that forgot to extend {@code Model} fails startup
 * in the scanner rather than being skipped. A {@code @CmsType} class that isn't an entity never reaches Hibernate,
 * so it is not seen at all; an entity without {@code @CmsType} (including every {@code @Extends} class) is ignored.
 */
public class CmsTypeRegistry {

    private final Map<String, CmsTypeDescriptor> byApiId;
    private final Map<Class<?>, CmsTypeDescriptor> byClass;

    // The only constructor: Spring passes in the EntityRegistry bean (constructor injection: each parameter gets the
    // bean of its type). Keep it single; with several constructors Spring needs @Autowired to pick one.
    public CmsTypeRegistry(EntityRegistry entityRegistry, ConfigurableListableBeanFactory beanFactory,
            CmsRecordRegistry records) {
        Map<String, CmsTypeDescriptor> ids = new LinkedHashMap<>();
        Map<Class<?>, CmsTypeDescriptor> classes = new LinkedHashMap<>();
        build(entityRegistry.entityClasses(), entityRegistry::isExtension, entityRegistry::extensionsOf,
                entityRegistry::activeClass,
                // Asks for the beans' names only, so no options provider is created while the registry is being built.
                c -> CmsOptionSources.candidates(beanFactory, c), records::namesFor).stream()
                .sorted(Comparator.comparing(CmsTypeDescriptor::apiId))
                .forEach(d -> {
                    ids.put(d.apiId(), d);
                    classes.put(d.entityClass(), d);
                });
        this.byApiId = ids;
        this.byClass = classes;
    }

    /**
     * Package-private so a unit test can feed it fixture classes without a database. Fails on duplicate apiIds.
     *
     * @param activeClass what the entity registry's {@code activeClass} does; it throws for a class that is neither
     *                    an entity nor a replaceable base, which means "not a type we can link to" here
     * @param beansOf     the names of the beans of a class (see {@link CmsTypeScanner.Lookups})
     * @param recordsOf   the names of the records a list may hold (see {@link CmsTypeScanner.Lookups})
     */
    @SuppressWarnings("unchecked")
    static List<CmsTypeDescriptor> build(Collection<Class<?>> entities, Predicate<Class<?>> isExtension,
            Function<Class<? extends Model>, List<ExtensionInfo>> extensionsOf,
            Function<Class<? extends Model>, Class<? extends Model>> activeClass,
            Function<Class<?>, List<String>> beansOf, BiFunction<String, Class<?>, List<String>> recordsOf) {
        Set<Class<?>> cmsTypes = cmsTypes(entities, isExtension);
        CmsTypeScanner.Lookups lookups =
                new CmsTypeScanner.Lookups(linkTargets(cmsTypes, activeClass), beansOf, recordsOf);

        Map<String, Class<?>> seen = new LinkedHashMap<>();
        List<CmsTypeDescriptor> result = new ArrayList<>();
        for (Class<?> c : entities) {
            if (!cmsTypes.contains(c)) {
                continue;
            }
            // The cast is unchecked on purpose: the scanner rejects a class that isn't a Model with a clear message.
            Class<? extends Model> modelClass = (Class<? extends Model>) c;
            List<ExtensionInfo> extensions = Model.class.isAssignableFrom(c) ? extensionsOf.apply(modelClass) : List.of();
            CmsTypeDescriptor d = CmsTypeScanner.describe(modelClass, extensions, lookups);
            Class<?> other = seen.put(d.apiId(), c);
            if (other != null) {
                throw new AquilaStartupException("Two content types share the apiId '" + d.apiId() + "': "
                        + other.getName() + " and " + c.getName());
            }
            result.add(d);
        }
        return result;
    }

    /**
     * Which content type a link to a class leads to, or null when it isn't one. For whoever must know before this
     * registry exists: the scan of the record classes, whose {@code LinkRef<T>} fields follow the same rule.
     */
    public static Function<Class<?>, Class<? extends Model>> linkTargets(EntityRegistry entityRegistry) {
        return linkTargets(cmsTypes(entityRegistry.entityClasses(), entityRegistry::isExtension),
                entityRegistry::activeClass);
    }

    /** The rule itself: the active class of the target if that is one of {@code cmsTypes}, otherwise null. */
    private static Function<Class<?>, Class<? extends Model>> linkTargets(Set<Class<?>> cmsTypes,
            Function<Class<? extends Model>, Class<? extends Model>> activeClass) {
        // A link target may name a replaceable base; the active class is the one that must be a @CmsType.
        return target -> {
            if (!Model.class.isAssignableFrom(target)) {
                return null;
            }
            try {
                Class<? extends Model> active = activeClass.apply(target.asSubclass(Model.class));
                return cmsTypes.contains(active) ? active : null;
            } catch (IllegalArgumentException notAnEntity) {
                return null;
            }
        };
    }

    // All entities, not just Models, so a @CmsType class that forgot to extend Model fails in the scanner instead of
    // being ignored. Extensions are left out: the type they extend describes them (and rejects an @CmsType on one).
    private static Set<Class<?>> cmsTypes(Collection<Class<?>> entities, Predicate<Class<?>> isExtension) {
        Set<Class<?>> cmsTypes = new HashSet<>();
        for (Class<?> c : entities) {
            if (!isExtension.test(c) && AnnotatedElementUtils.hasAnnotation(c, CmsType.class)) {
                cmsTypes.add(c);
            }
        }
        return cmsTypes;
    }

    /** Every type, sorted by apiId. */
    public List<CmsTypeDescriptor> all() {
        return List.copyOf(byApiId.values());
    }

    /** The type with this apiId, or empty if there is none. */
    public Optional<CmsTypeDescriptor> find(String apiId) {
        return Optional.ofNullable(byApiId.get(apiId));
    }

    /** The type with this apiId; a {@link CmsNotFoundException} if there is none. */
    public CmsTypeDescriptor get(String apiId) {
        return find(apiId).orElseThrow(() -> new CmsNotFoundException("unknown content type '" + apiId + "'"));
    }

    /**
     * Whether the public API shows this field at all. Every field does, except a {@code link} or {@code links} field
     * whose target type the public API doesn't serve ({@link CmsTypeDescriptor#isPublic()} is false: neither
     * {@code Publishable} nor {@code publicApi = true}). Such a type answers as if it didn't exist, so
     * the field is left out everywhere public: the data, the type's schema, filters and sorts. Leaving it out, rather
     * than showing it empty, means not even its existence leaks. The admin API shows every field.
     *
     * <p>The one rule that public data, the schema and the query parser all ask, so they can't drift apart. Whether a
     * <em>row</em> of a public target may be shown (published, not trashed) is the per-value rule in
     * {@code LinkTargets.visibleInPublic}.
     */
    public boolean inPublicApi(CmsFieldDescriptor f) {
        if (f.type() != CmsFieldType.LINK && f.type() != CmsFieldType.LINKS) {
            return true;
        }
        return f.linkTarget() != null && forClass(f.linkTarget()).map(CmsTypeDescriptor::isPublic).orElse(false);
    }

    /** The type's fields that the public API shows ({@link #inPublicApi}), in field order. */
    public List<CmsFieldDescriptor> publicFields(CmsTypeDescriptor t) {
        return t.fields().stream().filter(this::inPublicApi).toList();
    }

    /**
     * The descriptor for an entity class. A Hibernate lazy proxy is a runtime-generated <em>subclass</em> of the
     * entity (Hibernate's stand-in until the row is loaded), so we walk up the superclasses until a managed class
     * matches; that also unwraps proxies without needing an instance.
     */
    public Optional<CmsTypeDescriptor> forClass(Class<?> c) {
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            CmsTypeDescriptor d = byClass.get(k);
            if (d != null) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }
}
