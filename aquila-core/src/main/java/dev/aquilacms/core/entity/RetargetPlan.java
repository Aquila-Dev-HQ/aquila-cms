package dev.aquilacms.core.entity;

import dev.aquilacms.core.AquilaStartupException;
import jakarta.persistence.Entity;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.orm.jpa.persistenceunit.ManagedClassNameFilter;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;

/**
 * Which class is active for each replaceable base, and which associations must therefore be pointed at it.
 *
 * <p>Why it can't wait for Hibernate: Hibernate reads each association's target once, while it starts, and builds
 * the foreign keys and joins from it. Its finished entity list would tell us the active classes, but by then the
 * targets are fixed. So the decision is made first, from the classes alone.
 *
 * <p>It asks the filter that is really in effect, which may be the host application's instead of
 * {@link DefaultEntityFilter}, and looks at the finished list of classes, which the host may have written by hand.
 * So the plan never points at a class that Hibernate won't be given, and never names one the host left out.
 */
public final class RetargetPlan {

    private final DefaultEntityResolver.Resolution resolution;
    private final List<AssociationRetarget> retargets;

    private RetargetPlan(DefaultEntityResolver.Resolution resolution, List<AssociationRetarget> retargets) {
        this.resolution = resolution;
        this.retargets = List.copyOf(retargets);
    }

    /** As below, when no list of classes is known. */
    static RetargetPlan of(EntityCandidates candidates, ManagedClassNameFilter effectiveFilter) {
        return of(candidates, effectiveFilter, null);
    }

    /**
     * Makes the plan: settles the active class of each base under the filter and class list in effect, then lists
     * the associations to retarget. Throws {@link AquilaStartupException} when the classes break a rule (several
     * entities kept for one base, say) or an association can't be retargeted.
     *
     * @param effectiveFilter the filter Boot uses to choose the classes Hibernate gets
     * @param managedTypes    the finished list of those classes, or null if there is none. Boot makes it from its scan
     *                        and that filter; an application may write its own, and the filter is then never asked
     */
    public static RetargetPlan of(EntityCandidates candidates, ManagedClassNameFilter effectiveFilter,
            PersistenceManagedTypes managedTypes) {
        // An entity that the application's own list leaves out counts as dropped by the filter, so every rule below
        // holds for both. Boot's list leaves out nothing the filter keeps, so then the filter is used as it is.
        List<Class<?>> unlisted = managedTypes == null ? List.of() : candidates.classes().stream()
                .filter(c -> c.isAnnotationPresent(Entity.class) && effectiveFilter.matches(c.getName())
                        && !managedTypes.getManagedClassNames().contains(c.getName())).toList();
        Set<String> unlistedNames = unlisted.stream().map(Class::getName).collect(Collectors.toSet());
        ManagedClassNameFilter filter = unlisted.isEmpty() ? effectiveFilter
                : name -> effectiveFilter.matches(name) && !unlistedNames.contains(name);

        // Aquila's own filter drops exactly what the resolver excludes, so the resolver's answer (and its errors)
        // stand. The class is compared exactly, not with instanceof, because a host's subclass may override
        // matches(): then its answers decide, as for any host filter. If it calls super.matches(), it has opted
        // into Aquila's rules, including the error for two replacements of one default.
        var resolution = filter.getClass() == DefaultEntityFilter.class
                ? candidates.resolution()
                : underHostFilter(candidates.classes(), filter, unlisted);

        // An entity the filter drops must not be planned: naming it in the generated orm.xml would make Hibernate
        // map it after all. Only entities are checked, because Hibernate finds the mapped superclasses of a kept
        // entity by itself, even when the filter says no to them.
        List<Class<?>> mapped = candidates.classes().stream()
                .filter(c -> !c.isAnnotationPresent(Entity.class) || filter.matches(c.getName())).toList();
        return new RetargetPlan(resolution, AssociationPlanner.plan(mapped, resolution));
    }

    /** The associations to change, ordered by declaring class name, then field name. */
    public List<AssociationRetarget> retargets() {
        return retargets;
    }

    /** The answer under the filter in effect; the same as {@link EntityCandidates#resolution} with Aquila's own. */
    public DefaultEntityResolver.Resolution resolution() {
        return resolution;
    }

    /**
     * The host's filter decides, so Aquila's resolver isn't asked: it would refuse two replacements of one default
     * even when the filter keeps only one of them. Badly declared defaults are skipped here for the same reason. If
     * the filter keeps one that is an {@code @Entity}, {@code EntityRegistry} reports it once Hibernate has started;
     * {@code @DefaultEntity} on a class that isn't an entity goes unreported, as the registry sees only entities.
     *
     * <p>Keeping no entity for a base is not an error here. A site may not want a module's pages at all, or its
     * only list of classes may belong to a second database. It becomes an error only if something that is kept
     * still points at the base (see {@link AssociationPlanner} and {@code EntityRegistry}), so the sentence is
     * kept for them.
     */
    private static DefaultEntityResolver.Resolution underHostFilter(List<Class<?>> classes,
            ManagedClassNameFilter filter, List<Class<?>> unlisted) {
        Set<Class<?>> bases = new LinkedHashSet<>();
        classes.stream().filter(DefaultEntityResolver::isValidDefault).forEach(c -> bases.add(c.getSuperclass()));

        Set<Class<?>> excluded = new LinkedHashSet<>();
        Map<Class<?>, Class<?>> activeByBase = new LinkedHashMap<>();
        Map<Class<?>, String> unkept = new LinkedHashMap<>();
        for (Class<?> base : bases) {
            List<Class<?>> entities = classes.stream()
                    .filter(c -> c.getSuperclass() == base && isConcreteEntity(c)).toList();
            List<Class<?>> kept = entities.stream().filter(c -> filter.matches(c.getName())).toList();
            List<Class<?>> onlyUnlisted = entities.stream().filter(unlisted::contains).toList();
            if (kept.isEmpty()) {
                unkept.put(base, onlyUnlisted.isEmpty() ? notExactlyOne(base, entities, kept).getMessage()
                        : "The application's PersistenceManagedTypes keeps no entity for the replaceable base "
                                + base.getName() + " (it leaves out " + names(onlyUnlisted)
                                + "). Have it list exactly one of them, or leave their package out of the entity scan");
                excluded.addAll(entities);
                continue;
            }
            if (kept.size() > 1) {
                throw notExactlyOne(base, entities, kept);
            }
            activeByBase.put(base, kept.get(0));
            entities.stream().filter(c -> c != kept.get(0)).forEach(excluded::add);
        }
        return new DefaultEntityResolver.Resolution(excluded, activeByBase, unkept);
    }

    /** Whether the class is an {@code @Entity} that is not abstract. */
    private static boolean isConcreteEntity(Class<?> c) {
        return c.isAnnotationPresent(Entity.class) && !Modifier.isAbstract(c.getModifiers());
    }

    /**
     * The error for a host filter that keeps no entity for a base, or several. Returned rather than thrown, because
     * keeping none is not an error by itself: only the message is stored then.
     */
    private static AquilaStartupException notExactlyOne(Class<?> base, List<Class<?>> entities, List<Class<?>> kept) {
        String problem = kept.isEmpty()
                ? "keeps no entity for the replaceable base " + base.getName() + " (it drops " + names(entities) + ")"
                : "keeps several entities for the replaceable base " + base.getName() + ": " + names(kept);
        return new AquilaStartupException("The application's ManagedClassNameFilter " + problem
                + ". Have it keep exactly one of them, or remove it to use Aquila's (see DefaultEntityFilter)");
    }

    /** The class names as a bracketed list, for an error message. */
    private static String names(List<Class<?>> classes) {
        return classes.stream().map(Class::getName).toList().toString();
    }
}
