package dev.aquilacms.cms.config;

import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.jdbc.DatabaseDriver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Runs the CMS's own database migrations (cms_* tables) with a private Flyway instance and a separate history table
 * ({@code cms_flyway_history}), so the host's own migrations, if any, are untouched.
 */
@Configuration(proxyBeanMethods = false)
public class CmsMigrationConfiguration {

    // Name of the migrator bean; every EntityManagerFactory is made to depend on it.
    static final String BEAN_NAME = "aquilaCmsFlyway";
    // Bean name under which Spring Boot's Flyway auto-configuration runs the HOST's migrations.
    static final String HOST_FLYWAY_BEAN = "flywayInitializer";

    /**
     * Deliberately NOT a bean of type {@code Flyway}: Spring Boot's own Flyway auto-configuration backs off when any
     * Flyway bean exists, which would silently stop the HOST's migrations. This small holder builds Flyway privately.
     * {@code initMethod} makes Spring call {@code migrate()} right after the bean is created.
     */
    @Bean(name = BEAN_NAME, initMethod = "migrate")
    public CmsMigrator aquilaCmsFlyway(DataSource dataSource) {
        return new CmsMigrator(dataSource);
    }

    /**
     * A static {@code BeanFactoryPostProcessor} runs very early, while bean definitions are still editable. It makes
     * every EntityManagerFactory (Hibernate) depend on our migrator, so the tables exist before Hibernate validates.
     * It must be static so Spring can call it without first creating this configuration class.
     *
     * <p>It also orders us AFTER the host's own Flyway (Boot's bean "flywayInitializer", if the host has one). Our
     * baselineOnMigrate copes with a schema the host filled first, but the host's Flyway would refuse a schema that
     * already holds our tables and has no history table of its own. Referenced by name only, so we need no
     * dependency on Boot's Flyway module.
     */
    @Bean
    static BeanFactoryPostProcessor aquilaCmsFlywayDependsOnPostProcessor() {
        return (ConfigurableListableBeanFactory beanFactory) -> {
            if (beanFactory.containsBeanDefinition(HOST_FLYWAY_BEAN)) {
                beanFactory.getBeanDefinition(BEAN_NAME).setDependsOn(HOST_FLYWAY_BEAN);
            }
            for (String name : beanFactory.getBeanNamesForType(EntityManagerFactory.class, true, false)) {
                BeanDefinition definition = beanFactory.getBeanDefinition(name);
                var dependsOn = new ArrayList<>(Arrays.asList(
                        definition.getDependsOn() == null ? new String[0] : definition.getDependsOn()));
                if (!dependsOn.contains(BEAN_NAME)) {
                    dependsOn.add(BEAN_NAME);
                    definition.setDependsOn(dependsOn.toArray(String[]::new));
                }
            }
        };
    }

    /** Holder around a private Flyway; see {@link #aquilaCmsFlyway}. */
    public static class CmsMigrator {

        private final Flyway flyway;

        /**
         * Configures Flyway for the data source's database, with that vendor's scripts. Nothing runs until
         * {@link #migrate}.
         */
        CmsMigrator(DataSource dataSource) {
            String vendor = detectVendor(dataSource);
            this.flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/aquila-cms/" + vendor)
                    // Flyway quotes this name as written. H2 folds unquoted names to UPPER case and PostgreSQL to
                    // lower case, so match each, otherwise "select ... from cms_flyway_history" wouldn't find it.
                    .table(vendor.equals("h2") ? "CMS_FLYWAY_HISTORY" : "cms_flyway_history")
                    // Host DBs already contain tables; baseline lets Flyway adopt a non-empty schema.
                    .baselineOnMigrate(true)
                    .baselineVersion("0")
                    .load();
        }

        /** Applies the CMS migrations that have not run yet. Spring calls it as the bean's init method. */
        public void migrate() {
            flyway.migrate();
        }

        /**
         * {@code "postgresql"} or {@code "h2"}, worked out from the JDBC URL of a connection. Throws an
         * {@code IllegalStateException}, which stops the startup, for any other database or when no connection can be
         * had.
         */
        static String detectVendor(DataSource dataSource) {
            String url;
            try (Connection c = dataSource.getConnection()) {
                url = c.getMetaData().getURL();
            } catch (SQLException e) {
                throw new IllegalStateException("Aquila CMS could not read database metadata", e);
            }
            String id = DatabaseDriver.fromJdbcUrl(url).getId();
            if (!id.equals("postgresql") && !id.equals("h2")) {
                throw new IllegalStateException("Aquila CMS supports PostgreSQL and H2; detected " + id);
            }
            return id;
        }
    }
}
