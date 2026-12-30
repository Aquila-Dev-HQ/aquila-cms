package dev.aquilacms.core.entity;

import dev.aquilacms.core.AquilaStartupException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.core.io.ResourceLoader;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypesScanner;
import org.springframework.util.ClassUtils;
import org.springframework.util.function.SingletonSupplier;

/**
 * Every class in the entity packages that JPA could map, before any filter: entities, mapped superclasses and
 * embeddables.
 *
 * <p>Why it is a bean of its own: two others need this list, {@link DefaultEntityFilter} (which defaults to hide
 * from Hibernate) and {@link RetargetPlan} (which associations to point elsewhere). Spring creates one instance of
 * a bean and hands the same one to everyone who asks, so the classpath is scanned once and both work from the same
 * list. (Boot still does its own scan, the filtered one that Hibernate gets.)
 *
 * <p>The scan waits for the first question rather than running when the bean is created. Creating the bean then
 * costs nothing and can't fail, however early Spring does it.
 */
public final class EntityCandidates {

    // SingletonSupplier is Spring's "compute on first get(), then remember", safe with several threads. A failed
    // scan is not remembered.
    private final Supplier<List<Class<?>>> classes;
    private final Supplier<DefaultEntityResolver.Resolution> resolution =
            SingletonSupplier.of(() -> DefaultEntityResolver.resolve(classes()));

    private EntityCandidates(Supplier<List<Class<?>>> classes) {
        this.classes = SingletonSupplier.of(classes);
    }

    /**
     * Uses Boot's own scanner over the packages Boot uses ({@link DefaultEntityFilter#entityPackages}), but with
     * no filter: to know whether a default is replaced we must see all the entities.
     */
    public static EntityCandidates scan(BeanFactory beanFactory, ResourceLoader resourceLoader) {
        return new EntityCandidates(() -> scanNow(beanFactory, resourceLoader));
    }

    /** Test builder: these classes, no scan. */
    static EntityCandidates of(Collection<Class<?>> classes) {
        return new EntityCandidates(() -> List.copyOf(classes));
    }

    /**
     * The scanned classes, as an unmodifiable list. The first call runs the scan, so it is the one that can throw
     * {@link AquilaStartupException} (for a class that can't be loaded).
     */
    public List<Class<?>> classes() {
        return classes.get();
    }

    /** Which defaults are replaced and which class is active per base, by Aquila's own rules. */
    public DefaultEntityResolver.Resolution resolution() {
        return resolution.get();
    }

    /**
     * Runs the scan and loads each class it names, with the bean factory's class loader when it has one. A class
     * that can't be loaded stops the startup.
     */
    private static List<Class<?>> scanNow(BeanFactory beanFactory, ResourceLoader resourceLoader) {
        List<String> packages = DefaultEntityFilter.entityPackages(beanFactory);
        ClassLoader loader = beanFactory instanceof ConfigurableBeanFactory cbf
                && cbf.getBeanClassLoader() != null ? cbf.getBeanClassLoader() : ClassUtils.getDefaultClassLoader();

        List<Class<?>> classes = new ArrayList<>();
        var managed = new PersistenceManagedTypesScanner(resourceLoader).scan(packages.toArray(String[]::new));
        for (String name : managed.getManagedClassNames()) {
            try {
                classes.add(ClassUtils.forName(name, loader));
            } catch (ClassNotFoundException | LinkageError e) {
                throw new AquilaStartupException("Cannot load entity class " + name + ": " + e);
            }
        }
        return List.copyOf(classes);
    }
}
