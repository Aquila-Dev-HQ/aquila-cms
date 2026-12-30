package dev.aquilacms.core;

import dev.aquilacms.core.entity.AssociationRetarget;
import dev.aquilacms.core.entity.DefaultEntityResolver;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.PluralAttribute;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import org.hibernate.Version;
import org.springframework.orm.jpa.SharedEntityManagerCreator;

/**
 * Knows every {@link Model} entity, which class is active for each replaceable base
 * ({@link DefaultEntity}) and which {@link Extends extensions} each entity has. It is built from what
 * Hibernate actually mapped, not from a list of its own, so it can never disagree with the database layer.
 *
 * <p>It is a singleton bean created at startup, so every rule is checked in the constructor and a
 * violation stops the application before it serves a request: when creating a bean throws, Spring ends
 * the startup.
 *
 * <p>Rules checked for each {@code @Extends} class: it extends {@link Model}; its target is not itself
 * an extension; the target is a managed entity or a replaceable base, and not a default that a site
 * entity replaced; and it has exactly one {@code @OneToOne @MapsId} field pointing at the target. That field
 * may be declared on the extension or inherited from a {@code @MappedSuperclass} above it, and can be typed with:
 * <ul>
 *   <li>the target itself, or an entity above it;
 *   <li>the replaceable base, which Aquila points at the active class before Hibernate starts (see
 *       {@link AssociationRetarget}); a module should use this one, as it can't know which class a site makes active;
 *   <li>anything the target fits in, when {@code targetEntity} names the target or an entity above it.
 * </ul>
 *
 * <p>Checked for <em>every</em> association typed with a replaceable base, extension link or not: Hibernate
 * really did point it at the active class.
 */
public class EntityRegistry {

    /** Used only by {@link #extensionOf}; null in a test that never looks an extension up. */
    private final EntityManager em;
    /** Every managed entity class, {@link Model} or not. */
    private final Set<Class<?>> allEntities = new LinkedHashSet<>();
    /** The managed entities that extend {@link Model} and are not extensions, by class name. */
    private final Set<Class<? extends Model>> modelEntities = new LinkedHashSet<>();
    /** The managed entities annotated {@link Extends}, by class name. */
    private final Set<Class<?>> extensionClasses = new LinkedHashSet<>();
    /** Each replaceable base mapped to its active class: the default, or the site entity that replaced it. */
    private final Map<Class<?>, Class<?>> activeByBase = new LinkedHashMap<>();
    /** The validated extensions of each (active) target class, by {@code order} then class name. */
    private final Map<Class<?>, List<ExtensionInfo>> extensionsByTarget = new LinkedHashMap<>();

    /** Reads the managed entities from Hibernate's metamodel (its list of mapped classes). */
    public EntityRegistry(EntityManagerFactory emf) {
        this(emf, null);
    }

    /** As the constructor below, for an application without associations typed with a replaceable base. */
    public EntityRegistry(EntityManagerFactory emf, DefaultEntityResolver.Resolution resolution) {
        this(emf, resolution, List.of());
    }

    /**
     * Builds the registry from Hibernate's metamodel and checks every rule in the class comment, then checks that
     * Hibernate really pointed each planned association at its active class. A broken rule throws
     * {@link AquilaStartupException}.
     *
     * <p>Why the resolution is needed: when a site replaces a default, the startup filter removes the default from
     * what Hibernate sees. The metamodel then holds only the replacement, so from the metamodel alone
     * nobody can tell that the abstract base is replaceable, and {@code activeClass(AbstractGadget)}
     * or an {@code @Extends} naming the removed default could not be understood. The plan still
     * remembers, so we merge its answer with what we can work out from the metamodel.
     *
     * @param resolution which class is active for each replaceable base, as decided before Hibernate started
     *                   (see {@code RetargetPlan}), or null when nobody decided
     * @param retargets  the associations Hibernate was told to point at an active class
     */
    public EntityRegistry(EntityManagerFactory emf, DefaultEntityResolver.Resolution resolution,
                          List<AssociationRetarget> retargets) {
        // A "shared" EntityManager is a Spring proxy: each call uses the EntityManager of the current
        // transaction, so one instance can live in a singleton bean.
        this(entityClasses(emf), resolution, retargets, SharedEntityManagerCreator.createSharedEntityManager(emf));
        checkRetargeted(retargets, (entity, attribute) -> metamodelTarget(emf, entity, attribute));
    }

    /** Test builder: no Hibernate needed, just entity classes (and an EntityManager, or null). */
    static EntityRegistry of(Collection<Class<?>> entityClasses, EntityManager em) {
        return of(entityClasses, null, em);
    }

    /** Test builder with a resolution; see the public constructor for why. */
    static EntityRegistry of(Collection<Class<?>> entityClasses, DefaultEntityResolver.Resolution resolution,
                             EntityManager em) {
        return of(entityClasses, resolution, List.of(), em);
    }

    /** Test builder with retargets, trusting that Hibernate obeyed them. */
    static EntityRegistry of(Collection<Class<?>> entityClasses, DefaultEntityResolver.Resolution resolution,
                             List<AssociationRetarget> retargets, EntityManager em) {
        return new EntityRegistry(entityClasses, resolution, retargets, em);
    }

    /** Test builder that also runs the post-boot check; {@code metamodelTarget} answers in Hibernate's place. */
    static EntityRegistry of(Collection<Class<?>> entityClasses, DefaultEntityResolver.Resolution resolution,
                             List<AssociationRetarget> retargets, EntityManager em,
                             BiFunction<Class<?>, String, Class<?>> metamodelTarget) {
        EntityRegistry registry = new EntityRegistry(entityClasses, resolution, retargets, em);
        registry.checkRetargeted(retargets, metamodelTarget);
        return registry;
    }

    /** The Java class of every entity in Hibernate's metamodel. */
    private static List<Class<?>> entityClasses(EntityManagerFactory emf) {
        List<Class<?>> classes = new ArrayList<>();
        for (EntityType<?> type : emf.getMetamodel().getEntities()) {
            classes.add(type.getJavaType());
        }
        return classes;
    }

    /**
     * The class Hibernate says an association points at (the element type for a collection), or null if it doesn't
     * know the attribute. The Java field can't tell us: it is still typed with the base.
     */
    private static Class<?> metamodelTarget(EntityManagerFactory emf, Class<?> entity, String attribute) {
        for (Attribute<?, ?> a : emf.getMetamodel().entity(entity).getAttributes()) {
            if (a.getName().equals(attribute)) {
                return a instanceof PluralAttribute<?, ?, ?> p ? p.getElementType().getJavaType() : a.getJavaType();
            }
        }
        return null;
    }

    /**
     * Does the work for the public constructors and the test builders: refuses an entity that should have been left
     * out but is still managed, settles the active class of each base, sorts the entities into models and
     * extensions, and validates each extension (see {@link #register}).
     *
     * @param resolution the answer decided before Hibernate started, or null; where the metamodel also gives an
     *                   answer for a base, the metamodel's is used
     */
    private EntityRegistry(Collection<Class<?>> entityClasses, DefaultEntityResolver.Resolution resolution,
                           List<AssociationRetarget> retargets, EntityManager em) {
        this.em = em;
        this.allEntities.addAll(entityClasses);
        DefaultEntityResolver.Resolution fromMetamodel = DefaultEntityResolver.resolve(entityClasses);

        // A default that is still managed next to its replacement means the application gave Hibernate its own list
        // of entities, which no ManagedClassNameFilter is asked about. (A filter that keeps both classes was already
        // refused by RetargetPlan, before Hibernate started.) Two active classes for one base would be ambiguous,
        // so fail rather than guess.
        Set<Class<?>> shouldBeGone = new LinkedHashSet<>(fromMetamodel.excluded());
        if (resolution != null) {
            shouldBeGone.addAll(resolution.excluded());
        }
        for (Class<?> c : entityClasses) {
            if (shouldBeGone.contains(c)) {
                if (!c.isAnnotationPresent(DefaultEntity.class)) {
                    // The host's filter chose another class over this replacement, yet Hibernate was given it.
                    throw new AquilaStartupException(c.getName() + " is still managed, although the application's "
                            + "ManagedClassNameFilter leaves it out. An EntityManagerFactory or list of managed "
                            + "types defined by the application bypasses that filter; have it leave the class out too");
                }
                throw new AquilaStartupException(c.getName() + " is a @DefaultEntity that a site entity replaces, but "
                        + "it is still managed. An EntityManagerFactory or list of managed types defined by the "
                        + "application lists it; have it leave the class out");
            }
        }

        if (resolution != null) {
            activeByBase.putAll(resolution.activeByBase());
        }
        activeByBase.putAll(fromMetamodel.activeByBase());

        List<Class<?>> sorted = entityClasses.stream().sorted(Comparator.comparing(Class::getName)).toList();
        for (Class<?> c : sorted) {
            if (c.isAnnotationPresent(Extends.class)) {
                extensionClasses.add(c);
            } else if (Model.class.isAssignableFrom(c)) {
                modelEntities.add(c.asSubclass(Model.class));
            }
        }
        Map<Field, Class<?>> retargeted = new HashMap<>();
        retargets.forEach(r -> retargeted.put(r.field(), r.target()));
        for (Class<?> c : extensionClasses) {
            register(c, retargeted, resolution);
        }
        extensionsByTarget.values().forEach(list -> list.sort(
                Comparator.comparingInt(ExtensionInfo::order).thenComparing(i -> i.extensionClass().getName())));
    }

    /**
     * Stops the startup if Hibernate didn't follow the plan. Aquila hands it over as a generated {@code orm.xml},
     * and Hibernate 7.4 merges such a file over the annotations. That is Hibernate's behaviour, not ours, so a
     * later version could change it. An application that builds its own {@code EntityManagerFactory} without Boot's
     * {@code EntityManagerFactoryBuilder} never receives the plan at all. Without this check, such a relation could
     * end up wrong without anyone being told.
     *
     * <p>A field on a mapped superclass is checked on each entity below it, because that is where it becomes a
     * column. A plan for a class with no managed entity below it has nothing to check.
     */
    private void checkRetargeted(List<AssociationRetarget> retargets,
                                 BiFunction<Class<?>, String, Class<?>> metamodelTarget) {
        for (AssociationRetarget r : retargets) {
            for (Class<?> entity : allEntities) {
                if (!r.declaringClass().isAssignableFrom(entity)) {
                    continue;
                }
                Class<?> actual = metamodelTarget.apply(entity, r.field().getName());
                if (actual != r.target()) {
                    throw new AquilaStartupException("Hibernate did not retarget " + r.declaringClass().getName() + "."
                            + r.field().getName() + " to " + r.target().getName() + "; on entity " + entity.getName()
                            + (actual == null ? " it is not mapped" : " it points at " + actual.getName())
                            + ". Either the application sets up JPA itself, or Hibernate " + Version.getVersionString()
                            + " treats Aquila's generated orm.xml differently. Type the field with a concrete entity "
                            + "or set targetEntity, and see https://docs.aquila-cms.dev/further/limits");
                }
            }
        }
    }

    /**
     * Checks one {@code @Extends} class against the rules in the class comment and files it under its target, the
     * active class when it names a replaceable base. Throws {@link AquilaStartupException} naming the broken rule.
     *
     * @param retargeted each planned field mapped to the active class it is pointed at
     * @param resolution the answer decided before Hibernate started, or null
     */
    private void register(Class<?> ext, Map<Field, Class<?>> retargeted, DefaultEntityResolver.Resolution resolution) {
        if (!Model.class.isAssignableFrom(ext)) {
            throw new AquilaStartupException("@Extends class " + ext.getName() + " must extend "
                    + Model.class.getName());
        }
        Extends meta = ext.getAnnotation(Extends.class);
        Class<?> declared = meta.value();

        if (declared.isAnnotationPresent(Extends.class)) {
            throw new AquilaStartupException(ext.getName() + " extends " + declared.getName()
                    + ", which is itself an extension; extend the entity it extends instead");
        }
        String whyUnkept = resolution == null ? null : resolution.whyUnkept(declared);
        if (whyUnkept != null) {
            throw new AquilaStartupException(ext.getName() + " extends " + declared.getName() + ". " + whyUnkept);
        }
        Class<?> base = declared.getSuperclass();
        Class<?> replacement = base == null ? null : activeByBase.get(base);
        if (declared.isAnnotationPresent(DefaultEntity.class) && replacement != null && replacement != declared) {
            throw new AquilaStartupException(ext.getName() + " extends " + declared.getName()
                    + ", which has been replaced by " + replacement.getName()
                    + ". Extend the base " + base.getName() + " or the replacement instead");
        }
        Class<?> target;
        if (activeByBase.containsKey(declared)) {
            target = activeByBase.get(declared);          // a replaceable base: use whichever class is active
        } else if (modelEntities.contains(declared)) {
            target = declared;
        } else {
            throw new AquilaStartupException(ext.getName() + " extends " + declared.getName()
                    + ", which is neither a managed entity nor the base of a @DefaultEntity");
        }

        List<Field> candidates = new ArrayList<>();
        for (Class<?> k = ext; k != null && k != Object.class; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (f.isAnnotationPresent(OneToOne.class) && f.isAnnotationPresent(MapsId.class)
                        && pointsAt(f, target, retargeted)) {
                    candidates.add(f);
                }
            }
        }
        if (candidates.size() != 1) {
            throw new AquilaStartupException(ext.getName() + " needs exactly one @OneToOne @MapsId field of type "
                    + target.getName() + (declared == target ? "" : " or " + declared.getName())
                    + " (found " + candidates.size() + ")");
        }
        extensionsByTarget.computeIfAbsent(target, k -> new ArrayList<>()).add(new ExtensionInfo(
                ext.asSubclass(Model.class), target.asSubclass(Model.class), candidates.get(0), meta.order()));
    }

    /**
     * Whether an extension's link really leads to {@code target}. What counts is the class Hibernate uses, which
     * isn't always the field's Java type: {@code targetEntity} overrides it, and so does Aquila's plan. That class
     * must be an entity (one with {@code @MappedSuperclass} has no table to point at), the target or one above it.
     * The Java type matters too, because the target is assigned to the field.
     */
    private static boolean pointsAt(Field link, Class<?> target, Map<Field, Class<?>> retargeted) {
        Class<?> explicit = link.getAnnotation(OneToOne.class).targetEntity();
        Class<?> effective = explicit != void.class ? explicit : retargeted.getOrDefault(link, link.getType());
        return effective.isAnnotationPresent(Entity.class) && effective.isAssignableFrom(target)
                && link.getType().isAssignableFrom(target);
    }

    /**
     * Every entity class Hibernate mapped: {@link Model} or not, extensions included. It is for modules that
     * validate annotations over <em>all</em> entities (for example the CMS failing startup on a {@code @CmsType}
     * class that forgot to extend {@code Model}); {@link #modelEntities()} would silently hide such a class.
     */
    public Set<Class<?>> entityClasses() {
        return java.util.Collections.unmodifiableSet(allEntities);
    }

    /** Entity classes extending {@link Model}; extension classes are left out (see {@link #extensionsOf}). */
    public Set<Class<? extends Model>> modelEntities() {
        return java.util.Collections.unmodifiableSet(modelEntities);
    }

    /**
     * The class to instantiate or query: a managed entity gives itself, a replaceable base gives the
     * default or the site's replacement. Module code uses this instead of naming a default class.
     *
     * @throws IllegalArgumentException if the class is neither a managed {@link Model} entity nor a replaceable base
     */
    public Class<? extends Model> activeClass(Class<? extends Model> baseOrEntity) {
        Class<?> active = activeByBase.get(baseOrEntity);
        if (active != null) {
            return active.asSubclass(Model.class);
        }
        if (modelEntities.contains(baseOrEntity)) {
            return baseOrEntity;
        }
        throw new IllegalArgumentException(baseOrEntity.getName()
                + " is neither a managed entity nor the replaceable base of one");
    }

    /** Extensions of an entity (or of a base, meaning its active class), by {@code order} then class name. */
    public List<ExtensionInfo> extensionsOf(Class<? extends Model> entityClass) {
        Class<?> key = activeByBase.getOrDefault(entityClass, entityClass);
        return List.copyOf(extensionsByTarget.getOrDefault(key, List.of()));
    }

    /** Whether the class is a managed entity annotated {@link Extends}. */
    public boolean isExtension(Class<?> c) {
        return extensionClasses.contains(c);
    }

    /**
     * The extension row of an entity, or empty when none was saved yet. Because the extension shares
     * the target's id, it is a plain primary-key lookup. Call it inside a transaction: the row is
     * looked up now, unless this transaction has already loaded it.
     *
     * @throws IllegalArgumentException if {@code extensionClass} is not a managed {@code @Extends} entity
     */
    public <E extends Model> Optional<E> extensionOf(Model entity, Class<E> extensionClass) {
        if (!extensionClasses.contains(extensionClass)) {
            throw new IllegalArgumentException(extensionClass.getName() + " is not a registered @Extends entity");
        }
        return Optional.ofNullable(em.find(extensionClass, entity.getId()));
    }
}
