package dev.aquilacms.cms.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

/** Checks the bean-definition rewiring in isolation: a bare bean factory, no database, no application context. */
class MigrationOrderingTest {

    private final Class<?> emfClass = mock(EntityManagerFactory.class).getClass();

    private DefaultListableBeanFactory factory(boolean withHostFlyway) {
        DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
        bf.registerBeanDefinition("aquilaCmsFlyway",
                new RootBeanDefinition(CmsMigrationConfiguration.CmsMigrator.class));
        bf.registerBeanDefinition("entityManagerFactory", new RootBeanDefinition(emfClass));
        if (withHostFlyway) {
            bf.registerBeanDefinition("flywayInitializer", new RootBeanDefinition(Object.class));
        }
        return bf;
    }

    private void run(DefaultListableBeanFactory bf) {
        BeanFactoryPostProcessor pp = CmsMigrationConfiguration.aquilaCmsFlywayDependsOnPostProcessor();
        pp.postProcessBeanFactory(bf);
    }

    @Test
    void cmsMigratesAfterHostFlyway() {
        DefaultListableBeanFactory bf = factory(true);
        run(bf);
        assertThat(bf.getBeanDefinition("aquilaCmsFlyway").getDependsOn()).contains("flywayInitializer");
    }

    @Test
    void noHostFlywayMeansNoDependency() {
        DefaultListableBeanFactory bf = factory(false);
        run(bf);
        assertThat(bf.getBeanDefinition("aquilaCmsFlyway").getDependsOn()).isNullOrEmpty();
    }

    @Test
    void entityManagerFactoryWaitsForCmsMigrations() {
        DefaultListableBeanFactory bf = factory(true);
        run(bf);
        assertThat(bf.getBeanDefinition("entityManagerFactory").getDependsOn()).contains("aquilaCmsFlyway");
    }
}
