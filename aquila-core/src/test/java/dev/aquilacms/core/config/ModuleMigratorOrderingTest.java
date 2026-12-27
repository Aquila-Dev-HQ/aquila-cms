package dev.aquilacms.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import dev.aquilacms.core.migrate.ModuleMigrations;
import dev.aquilacms.core.migrate.ModuleMigrator;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

/** Checks the bean-definition rewiring in isolation: a bare bean factory, no database, no application context. */
class ModuleMigratorOrderingTest {

    private static final String MIGRATOR = "aquilaCoreModuleMigrator";

    private static DefaultListableBeanFactory rewired(String... otherBeans) {
        var beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerBeanDefinition("demoModuleMigrations", new RootBeanDefinition(ModuleMigrations.class));
        return rewire(beanFactory, otherBeans);
    }

    private static DefaultListableBeanFactory rewire(DefaultListableBeanFactory beanFactory, String... otherBeans) {
        beanFactory.registerBeanDefinition(MIGRATOR, new RootBeanDefinition(ModuleMigrator.class));
        var emf = new RootBeanDefinition(mock(EntityManagerFactory.class).getClass());
        emf.setDependsOn("somethingElse");
        beanFactory.registerBeanDefinition("entityManagerFactory", emf);
        for (String name : otherBeans) {
            beanFactory.registerBeanDefinition(name, new RootBeanDefinition(Object.class));
        }
        AquilaCoreAutoConfiguration.aquilaCoreModuleMigratorDependsOnPostProcessor()
                .postProcessBeanFactory(beanFactory);
        return beanFactory;
    }

    @Test
    void migratesAfterTheSitesAndTheCmsMigrations() {
        assertThat(rewired("flywayInitializer", "aquilaCmsFlyway").getBeanDefinition(MIGRATOR).getDependsOn())
                .containsExactly("flywayInitializer", "aquilaCmsFlyway");
    }

    @Test
    void dependsOnlyOnMigrationsThatExist() {
        assertThat(rewired("aquilaCmsFlyway").getBeanDefinition(MIGRATOR).getDependsOn())
                .containsExactly("aquilaCmsFlyway");
        assertThat(rewired().getBeanDefinition(MIGRATOR).getDependsOn()).isNullOrEmpty();
    }

    @Test
    void entityManagerFactoryWaitsAndKeepsItsOtherDependencies() {
        assertThat(rewired().getBeanDefinition("entityManagerFactory").getDependsOn())
                .containsExactly("somethingElse", MIGRATOR);
    }

    /** Otherwise a site that runs its own Flyway after Hibernate would get a circular dependency from us. */
    @Test
    void withoutModuleMigrationsTheOrderIsLeftAlone() {
        var beanFactory = rewire(new DefaultListableBeanFactory(), "flywayInitializer", "aquilaCmsFlyway");

        assertThat(beanFactory.getBeanDefinition(MIGRATOR).getDependsOn()).isNullOrEmpty();
        assertThat(beanFactory.getBeanDefinition("entityManagerFactory").getDependsOn())
                .containsExactly("somethingElse");
    }
}
