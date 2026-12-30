package dev.aquilacms.core.config;

import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.EntityRegistry;
import dev.aquilacms.core.entity.AssociationRetarget;
import dev.aquilacms.core.entity.DefaultEntityFilter;
import dev.aquilacms.core.entity.EntityCandidates;
import dev.aquilacms.core.entity.RetargetPlan;
import dev.aquilacms.core.migrate.ModuleMigrations;
import dev.aquilacms.core.migrate.ModuleMigrator;
import jakarta.persistence.EntityManagerFactory;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanCurrentlyInCreationException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ResourceLoader;
import org.springframework.orm.jpa.persistenceunit.ManagedClassNameFilter;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.util.StringUtils;

/**
 * Entry point of the framework: an auto-configuration, a class of bean definitions that Spring Boot loads by itself
 * because the jar is on the classpath. Boot finds its name in the jar's {@code AutoConfiguration.imports} file.
 *
 * <p>{@code beforeName} orders it ahead of Hibernate's own setup, so beans added here later can
 * influence which entity classes Hibernate sees. The class is named by string because it is not
 * necessarily on the compile classpath.
 */
@AutoConfiguration(beforeName = "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration")
public class AquilaCoreAutoConfiguration {

    /** The bean that runs the modules' migrations; named so that other bean definitions can depend on it. */
    private static final String MODULE_MIGRATOR = "aquilaCoreModuleMigrator";
    /** The bean with which Spring Boot's Flyway auto-configuration runs the site's own migrations. */
    private static final String SITE_FLYWAY = "flywayInitializer";
    /** The bean that runs the CMS's migrations. */
    private static final String CMS_FLYWAY = "aquilaCmsFlyway";

    /**
     * The one scan of the entity packages, shared by the filter and the plan below: a bean is a singleton, so both
     * get the same object. It scans when first asked, not here (see {@link EntityCandidates}).
     *
     * <p>{@code static} for the same reason as the filter, which needs it: a static {@code @Bean} method can be
     * called without an instance of this configuration class, so nothing else is created early on its account.
     */
    @Bean
    public static EntityCandidates aquilaCoreEntityCandidates(BeanFactory beanFactory, ResourceLoader resourceLoader) {
        return EntityCandidates.scan(beanFactory, resourceLoader);
    }

    /**
     * Boot's entity scanner asks this bean about each candidate class (see {@link DefaultEntityFilter}).
     * It is {@code static} so Spring can create it early, before this configuration class is itself
     * instantiated, because the JPA setup needs it very early. {@code @ConditionalOnMissingBean} is the
     * Boot idiom for "a default the app may override": an app defining its own filter wins.
     */
    @Bean
    @ConditionalOnMissingBean(ManagedClassNameFilter.class)
    public static DefaultEntityFilter aquilaCoreDefaultEntityFilter(EntityCandidates candidates) {
        return new DefaultEntityFilter(candidates);
    }

    /**
     * Which associations to point at which active class, decided before Hibernate starts because Hibernate reads an
     * association's target only once, while starting (see {@link RetargetPlan}). {@code static} because it is part
     * of that same early setup.
     *
     * <p>It has no {@code @ConditionalOnMissingBean} and asks for the filter by its interface, so it follows a
     * host's own filter just as it follows ours. {@code getIfAvailable} is how Boot itself looks the filter up: with
     * no filter every class is kept, and it is an error when there are several and none is
     * {@code @Primary}. Using the same call means the plan and Hibernate's class list obey the same filter.
     *
     * <p>{@code PersistenceManagedTypes} is that class list itself, the one Boot hands to Hibernate. Normally Boot
     * makes it from its scan and the filter, and it tells us nothing new. An application may define its own instead,
     * a bean that names its entity classes one by one. The plan has to respect that list: Hibernate maps every entity
     * our generated orm.xml names, so naming one the application left out would bring it back. {@code getIfUnique}
     * gives null rather than an error when there is no such bean, as in an application that builds its own
     * {@code EntityManagerFactory}, where Boot makes no list.
     *
     * <p>The parameter name {@code persistenceManagedTypes} matters; keep it the same as Boot's own. When an
     * application has two beans of this type and neither is {@code @Primary}, Spring breaks the tie by picking the
     * bean whose name equals the parameter name. Boot's {@code entityManagerFactory} method calls its parameter
     * {@code persistenceManagedTypes}, so with any other name here Aquila could read a different list than the one
     * Hibernate is given.
     */
    @Bean
    public static RetargetPlan aquilaCoreRetargetPlan(EntityCandidates candidates,
            ObjectProvider<ManagedClassNameFilter> filters,
            ObjectProvider<PersistenceManagedTypes> persistenceManagedTypes) {
        return RetargetPlan.of(candidates, filters.getIfAvailable(() -> className -> true),
                persistenceManagedTypes.getIfUnique());
    }

    /**
     * Hands the plan to Hibernate. {@code HibernatePropertiesCustomizer} is Boot's hook for changing Hibernate's
     * settings: just before starting Hibernate, Boot passes the settings map to every bean of this type, which may
     * add to it. {@code RetargetMetadataContributor} reads the setting back on the other side.
     *
     * <p>A setting, because Hibernate creates that contributor itself and Spring can't inject anything into it. A
     * static field would work too, but would be shared by every application in the JVM (tests start several).
     *
     * <p>Without anything to retarget the setting is left out, and Hibernate starts exactly as it would without us.
     *
     * <p>An application that builds its own {@code EntityManagerFactory} without Boot's
     * {@code EntityManagerFactoryBuilder} never gets here; its base-typed associations stop the startup instead. A
     * factory made with that builder does get the setting, whichever entities it manages. That includes a second
     * factory for another database: Boot passes only the settings here, not which factory they are for.
     */
    @Bean
    public static HibernatePropertiesCustomizer aquilaCoreAssociationTargets(RetargetPlan plan) {
        return settings -> {
            if (!plan.retargets().isEmpty()) {
                settings.put(AssociationRetarget.SETTING, AssociationRetarget.encode(plan.retargets()));
            }
        };
    }

    /**
     * The registry is built from Hibernate's finished list of entities, so it needs the
     * {@code EntityManagerFactory}; Spring creates that first because we ask for it here (it fills the
     * parameters of a {@code @Bean} method with the beans of those types).
     *
     * <p>The plan was made before Hibernate started. The registry takes its answer to "which class is active?", which
     * holds under any {@code ManagedClassNameFilter}, ours or the host's, and checks that Hibernate followed it.
     */
    @Bean
    public EntityRegistry aquilaCoreEntityRegistry(EntityManagerFactory emf, RetargetPlan plan) {
        return new EntityRegistry(emf, plan.resolution(), plan.retargets());
    }

    /**
     * Runs the migrations that modules ship (see {@link ModuleMigrator}). {@code initMethod} makes Spring call
     * {@code migrate()} right after creating the bean. An {@code ObjectProvider} fetches beans only when asked and
     * accepts that there are none, so a site without such a module is left alone.
     *
     * <p>A module's {@code ModuleMigrations} method need not be {@code static}. One case can't work, though: a
     * non-static method makes Spring create the class around it first, and if that class needs Hibernate (an
     * {@code EntityManagerFactory}, a repository), Hibernate is waiting for these migrations, which are waiting for
     * that class. Spring reports that circle without mentioning migrations, so it is reworded here.
     */
    @Bean(name = MODULE_MIGRATOR, initMethod = "migrate")
    public static ModuleMigrator aquilaCoreModuleMigrator(ObjectProvider<ModuleMigrations> modules,
            ObjectProvider<DataSource> dataSource) {
        try {
            return new ModuleMigrator(modules.stream().toList(), dataSource::getObject);
        } catch (BeanCreationException e) {
            // "Currently in creation" is Spring's name for a bean that is asked for while it is still being built.
            if (e.getMostSpecificCause() instanceof BeanCurrentlyInCreationException) {
                var failure = new AquilaStartupException("A ModuleMigrations bean is declared by a non-static @Bean method in \""
                        + e.getBeanName() + "\", which needs Hibernate, and Hibernate waits for the module's "
                        + "migrations; declare that @Bean method static, so Spring can call it without creating the "
                        + "class around it");
                failure.initCause(e);
                throw failure;
            }
            throw e;
        }
    }

    /**
     * Puts the modules' migrations in their place in the startup order: after the site's own and the CMS's, before
     * Hibernate, which may check at startup that its tables exist. Several beans each run migrations of their own,
     * and Spring creates beans in no promised order unless one is declared to depend on another.
     *
     * <p>A {@code BeanFactoryPostProcessor} runs very early, while the bean definitions (Spring's recipes for beans)
     * can still be edited. It must be {@code static} so Spring can call it without first creating this configuration
     * class.
     *
     * <p>The site's Flyway goes first because it would refuse a schema that already holds our tables and has no
     * history table of its own. The other two migrators are named by string, so this module needs neither of them.
     *
     * <p>Without a {@link ModuleMigrations} bean the order is left alone. A site may run its own Flyway after
     * Hibernate, and making Hibernate wait for that Flyway through us would be a circular dependency.
     */
    @Bean
    public static BeanFactoryPostProcessor aquilaCoreModuleMigratorDependsOnPostProcessor() {
        return beanFactory -> {
            // "false": look beans up by their declared type, without creating any this early.
            String[] modules = beanFactory.getBeanNamesForType(ModuleMigrations.class, true, false);
            if (modules.length == 0) {
                return;
            }
            String[] earlier = Stream.of(SITE_FLYWAY, CMS_FLYWAY)
                    .filter(beanFactory::containsBeanDefinition)
                    .toArray(String[]::new);
            beanFactory.getBeanDefinition(MODULE_MIGRATOR).setDependsOn(earlier);

            for (String name : beanFactory.getBeanNamesForType(EntityManagerFactory.class, true, false)) {
                // A factory handed to Spring as a finished object has no definition, and Hibernate is already running.
                if (beanFactory.containsBeanDefinition(name)) {
                    BeanDefinition factory = beanFactory.getBeanDefinition(name);
                    factory.setDependsOn(StringUtils.addStringToArray(factory.getDependsOn(), MODULE_MIGRATOR));
                }
            }
        };
    }
}
