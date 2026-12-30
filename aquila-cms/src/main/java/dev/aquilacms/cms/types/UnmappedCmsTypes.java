package dev.aquilacms.cms.types;

import dev.aquilacms.cms.content.CmsType;
import dev.aquilacms.core.EntityRegistry;
import dev.aquilacms.core.Model;
import dev.aquilacms.core.entity.DefaultEntityFilter;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;

/**
 * Warns at startup about {@code @CmsType} classes that Hibernate didn't map. Such a class is ignored by the CMS (only
 * entities can be content types), which on its own is silent: the type just never appears in the admin. Usually
 * {@code @Entity} was forgotten, so each one gets a WARN naming the class and the fix. It is a warning, not a
 * startup failure, because a site may have its reasons for such a class.
 *
 * <p>Where it looks: the same packages Spring Boot scans for entities ({@link DefaultEntityFilter#entityPackages}),
 * so a class outside them (a test fixture, a library's class the site never asked for) is never reported. The scan
 * is Spring's classpath scanner, the one behind {@code @ComponentScan}, asked for classes carrying {@code @CmsType}
 * instead of {@code @Component}.
 *
 * <p>Spring creates this bean once while the application starts (it is in the CMS's {@code @Import} list next to
 * {@link CmsTypeRegistry}), and the constructor does the work, so the check runs once per start.
 */
public class UnmappedCmsTypes {

    private static final Logger log = LoggerFactory.getLogger(UnmappedCmsTypes.class);

    private final List<Class<?>> found;

    /** Does the check: scans the entity packages and logs a WARN for each class found. */
    public UnmappedCmsTypes(EntityRegistry entities, BeanFactory beanFactory, ResourceLoader resourceLoader) {
        ClassLoader loader = beanFactory instanceof ConfigurableBeanFactory cbf && cbf.getBeanClassLoader() != null
                ? cbf.getBeanClassLoader() : ClassUtils.getDefaultClassLoader();
        List<Class<?>> candidates = candidates(DefaultEntityFilter.entityPackages(beanFactory), resourceLoader, loader);
        this.found = unmapped(candidates, entities.entityClasses());
        found.forEach(c -> log.warn(message(c)));
    }

    /** The classes warned about, by name. */
    public List<Class<?>> found() {
        return found;
    }

    /**
     * Concrete classes in {@code packages} that carry {@code @CmsType}, directly or inherited from a superclass
     * ({@code @CmsType} is {@code @Inherited}). Spring's scanner already leaves out abstract classes and interfaces:
     * an abstract {@code @CmsType} class is a legitimate base for the site's entities.
     */
    static List<Class<?>> candidates(Collection<String> packages, ResourceLoader resourceLoader, ClassLoader loader) {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.setResourceLoader(resourceLoader);
        scanner.addIncludeFilter(new AnnotationTypeFilter(CmsType.class, true, false));
        Set<Class<?>> out = new LinkedHashSet<>();
        for (String pkg : packages) {
            for (BeanDefinition candidate : scanner.findCandidateComponents(pkg)) {
                try {
                    out.add(ClassUtils.forName(candidate.getBeanClassName(), loader));
                } catch (ClassNotFoundException | LinkageError e) {
                    // Only a hint is lost: Hibernate's own scan reports a class that is broken and matters.
                    log.debug("Skipped {} while looking for unmapped @CmsType classes: {}",
                            candidate.getBeanClassName(), e.toString());
                }
            }
        }
        return new ArrayList<>(out);
    }

    /**
     * The candidates to warn about: concrete, marked {@code @CmsType} (the merged lookup {@link CmsTypeRegistry}
     * uses), and not mapped. Left alone:
     * <ul>
     *   <li>a {@code @MappedSuperclass}: a base whose fields are copied into its entities' tables, never a table of
     *       its own, so it is fine that it isn't an entity;</li>
     *   <li>a class that already has {@code @Entity}: in an entity package, Hibernate only misses one because a
     *       {@code ManagedClassNameFilter} left it out on purpose. That is every replaced {@code @DefaultEntity}
     *       (a default must be an {@code @Entity}; {@code DefaultEntityFilter.resolution().excluded()} lists the
     *       ones it removed), and anything a site's own filter removes. "Add {@code @Entity}" would be wrong
     *       advice for those.</li>
     * </ul>
     */
    static List<Class<?>> unmapped(Collection<Class<?>> candidates, Set<Class<?>> mapped) {
        return candidates.stream()
                .filter(c -> !c.isInterface() && !Modifier.isAbstract(c.getModifiers()))
                .filter(c -> AnnotatedElementUtils.hasAnnotation(c, CmsType.class))
                .filter(c -> !mapped.contains(c))
                .filter(c -> !c.isAnnotationPresent(MappedSuperclass.class) && !c.isAnnotationPresent(Entity.class))
                .sorted(Comparator.comparing(Class::getName))
                .toList();
    }

    /** The warning for one class: what is wrong and the fix, which includes extending {@code Model} if it doesn't. */
    static String message(Class<?> c) {
        String fix = Model.class.isAssignableFrom(c) ? "Add @Entity"
                : "Add @Entity and extend " + Model.class.getName();
        return c.getName() + " is marked @CmsType but is not a JPA entity, so the CMS ignores it. " + fix
                + " to make it a content type.";
    }
}
