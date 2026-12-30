package dev.aquilacms.core.entity;

import java.util.List;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.persistence.autoconfigure.EntityScanPackages;
import org.springframework.orm.jpa.persistenceunit.ManagedClassNameFilter;

/**
 * Keeps replaced {@code @DefaultEntity} classes away from Hibernate.
 *
 * <p>How it plugs in: at startup Spring Boot scans the entity packages for {@code @Entity} /
 * {@code @MappedSuperclass} classes and builds the list Hibernate is given (a
 * {@code PersistenceManagedTypes}). While doing so it asks the one {@link ManagedClassNameFilter}
 * bean, if there is one, "keep this class?" for every candidate. This class is that bean.
 *
 * <p>The catch: to know whether a default is replaced we must see all the entities, but Boot asks about
 * one class at a time. So the answer comes from {@link EntityCandidates}, which runs Boot's own scanner
 * over the same packages (with no filter) on the first question.
 */
public class DefaultEntityFilter implements ManagedClassNameFilter {

    private final EntityCandidates candidates;

    public DefaultEntityFilter(EntityCandidates candidates) {
        this.candidates = candidates;
    }

    /** Keeps every class except a default that a site entity replaced. The first call runs the scan. */
    @Override
    public boolean matches(String className) {
        return resolution().excluded().stream().noneMatch(c -> c.getName().equals(className));
    }

    /** Which defaults were replaced and which class is active per base; computed lazily, once. */
    public DefaultEntityResolver.Resolution resolution() {
        return candidates.resolution();
    }

    /**
     * The packages Boot scans for entities, by the rule of its {@code JpaBaseConfiguration}: the {@code @EntityScan}
     * packages if any, else the application's own packages (plus those auto-configurations add, such as the CMS's).
     * Public so a module that looks for its own annotations among entity candidates searches the same places.
     */
    public static List<String> entityPackages(BeanFactory beanFactory) {
        List<String> packages = EntityScanPackages.get(beanFactory).getPackageNames();
        if (packages.isEmpty() && AutoConfigurationPackages.has(beanFactory)) {
            packages = AutoConfigurationPackages.get(beanFactory);
        }
        return packages;
    }
}
