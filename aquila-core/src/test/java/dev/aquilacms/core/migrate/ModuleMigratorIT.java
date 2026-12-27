package dev.aquilacms.core.migrate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.coreapp.migrate.broken.BrokenModuleApp;
import com.example.coreapp.migrate.demo.DemoModuleApp;
import com.example.coreapp.migrate.ghost.GhostModuleApp;
import com.example.coreapp.migrate.misnamed.MisnamedModuleApp;
import com.example.coreapp.migrate.needshibernate.NeedsHibernateModuleApp;
import com.example.coreapp.migrate.nonstatic.NonStaticModuleApp;
import com.example.coreapp.migrate.site.SiteFlywayApp;
import com.example.coreapp.migrate.two.TwoModulesApp;
import com.example.coreapp.plain.PlainApp;
import dev.aquilacms.core.AquilaStartupException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Starts whole apps, each on its own H2 database. With {@code ddl-auto=validate} Hibernate creates nothing and only
 * checks that its tables are there, so every table seen here was made by a migration.
 */
class ModuleMigratorIT {

    private static final String VALIDATE = "spring.jpa.hibernate.ddl-auto=validate";

    /** Settings go in as arguments, which beat the test {@code application.yml} (see {@code DocsAssertions.start}). */
    private static ConfigurableApplicationContext start(Class<?> app, String url, String... properties) {
        String[] args = Stream.concat(Stream.of("spring.datasource.url=" + url), Stream.of(properties))
                .map(p -> "--" + p)
                .toArray(String[]::new);
        return new SpringApplicationBuilder(app).run(args);
    }

    private static String freshDatabase() {
        return "jdbc:h2:mem:" + UUID.randomUUID();
    }

    private static List<String> tables(ConfigurableApplicationContext ctx) {
        return ctx.getBean(JdbcTemplate.class).queryForList(
                "select TABLE_NAME from INFORMATION_SCHEMA.TABLES where TABLE_SCHEMA = 'PUBLIC'", String.class);
    }

    /** The migrations one history table says were run. Flyway also writes a row of its own, "table created". */
    private static List<String> applied(ConfigurableApplicationContext ctx, String historyTable) {
        // Flyway creates its columns quoted and in lower case, so H2 needs the quotes.
        return ctx.getBean(JdbcTemplate.class).queryForList(
                "select \"script\" from " + historyTable + " where \"type\" = 'SQL'", String.class);
    }

    @Test
    void moduleTablesExistBeforeHibernateValidates() {
        try (var ctx = start(DemoModuleApp.class, freshDatabase(), VALIDATE)) {
            assertThat(tables(ctx)).containsExactlyInAnyOrder("DEMO_THING", "DEMO_MODULE_FLYWAY_HISTORY");
            assertThat(applied(ctx, "DEMO_MODULE_FLYWAY_HISTORY")).containsExactly("V1__demo.sql");
        }
    }

    @Test
    void secondStartChangesNothing(@TempDir Path folder) {
        String url = "jdbc:h2:file:" + folder.resolve("db");
        String everything = "select * from DEMO_MODULE_FLYWAY_HISTORY";
        List<Map<String, Object>> history;
        try (var ctx = start(DemoModuleApp.class, url, VALIDATE)) {
            history = ctx.getBean(JdbcTemplate.class).queryForList(everything);
        }
        try (var ctx = start(DemoModuleApp.class, url, VALIDATE)) {
            assertThat(ctx.getBean(JdbcTemplate.class).queryForList(everything)).isEqualTo(history);
            assertThat(applied(ctx, "DEMO_MODULE_FLYWAY_HISTORY")).containsExactly("V1__demo.sql");
        }
    }

    @Test
    void twoModulesRunInNameOrder() {
        try (var ctx = start(TwoModulesApp.class, freshDatabase(), VALIDATE)) {
            assertThat(tables(ctx)).containsExactlyInAnyOrder("DEMO_THING", "DEMO_MODULE_FLYWAY_HISTORY",
                    "OTHER_THING", "OTHER_MODULE_FLYWAY_HISTORY");
        }
    }

    /** Uses its own module, because demo-module also has to work on a site without a {@code site_thing} table. */
    @Test
    void runsAfterTheSitesOwnFlyway() {
        try (var ctx = start(SiteFlywayApp.class, freshDatabase(), VALIDATE,
                "spring.flyway.enabled=true", "spring.flyway.locations=classpath:db/demo-site")) {
            assertThat(tables(ctx)).contains("SITE_THING", "SITE_USING_THING", "SITE_USING_MODULE_FLYWAY_HISTORY");
        }
    }

    @Test
    void appWithoutModuleMigrationsStartsUntouched() {
        try (var ctx = start(PlainApp.class, freshDatabase())) {
            assertThat(tables(ctx)).contains("WIDGET").noneMatch(table -> table.endsWith("_FLYWAY_HISTORY"));
        }
    }

    @Test
    void missingLocationIsAStartupError() {
        // close() is only reached if the application starts; then nothing is thrown, and the assertion fails.
        Throwable failure = catchThrowable(() -> start(GhostModuleApp.class, freshDatabase(), VALIDATE).close());

        assertThat(failure).isNotNull().rootCause()
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("\"ghost\"")
                .hasMessageContaining("classpath:db/ghost/h2");
    }

    /** Every module has its own V1, so Flyway's "version 1 failed" alone doesn't say whose. */
    @Test
    void failingMigrationNamesItsModule() {
        Throwable failure = catchThrowable(() -> start(BrokenModuleApp.class, freshDatabase(), VALIDATE).close());

        assertThat(ours(failure)).as("AquilaStartupException in the causes of %s", failure).isNotNull()
                .hasMessageContaining("\"broken-module\"")
                .hasMessageContaining("classpath:db/broken-module/h2")
                .hasMessageContaining("BROKEN_MODULE_FLYWAY_HISTORY")
                .hasCauseInstanceOf(FlywayException.class);
    }

    /** Flyway by itself skips such a file, and Hibernate would then complain about a missing table. */
    @Test
    void misnamedMigrationFileIsAStartupError() {
        Throwable failure = catchThrowable(() -> start(MisnamedModuleApp.class, freshDatabase()).close());

        assertThat(ours(failure)).as("AquilaStartupException in the causes of %s", failure).isNotNull()
                .hasMessageContaining("\"misnamed-module\"")
                .hasMessageContaining("classpath:db/misnamed-module/h2")
                .hasCauseInstanceOf(FlywayException.class)
                .hasStackTraceContaining("V1_init.sql");
    }

    @Test
    void nonStaticBeanMethodWorksWhenItsClassNeedsNothing() {
        try (var ctx = start(NonStaticModuleApp.class, freshDatabase(), VALIDATE)) {
            assertThat(applied(ctx, "DEMO_MODULE_FLYWAY_HISTORY")).containsExactly("V1__demo.sql");
        }
    }

    @Test
    void nonStaticBeanMethodInAClassThatNeedsHibernateIsAStartupError() {
        Throwable failure =
                catchThrowable(() -> start(NeedsHibernateModuleApp.class, freshDatabase(), VALIDATE).close());

        assertThat(ours(failure)).as("AquilaStartupException in the causes of %s", failure).isNotNull()
                .hasMessageContaining("needsHibernateModuleApp")
                .hasMessageContaining("declare that @Bean method static");
    }

    /** They would share a folder and a history table. */
    @Test
    void twoModulesWithOneNameAreAStartupError() {
        var twice = List.of(new ModuleMigrations("demo-module"), new ModuleMigrations("demo-module"));

        assertThat(catchThrowable(() -> new ModuleMigrator(twice, () -> null)))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("Two ModuleMigrations beans")
                .hasMessageContaining("\"demo-module\"");
    }

    /** Spring wraps our exception in one of its own for each bean that was waiting, so look for ours in the chain. */
    private static Throwable ours(Throwable failure) {
        return Stream.iterate(failure, Objects::nonNull, Throwable::getCause)
                .filter(AquilaStartupException.class::isInstance).findFirst().orElse(null);
    }

    @Test
    void unsupportedDatabaseIsNamed() throws SQLException {
        DatabaseMetaData metaData = mock();
        when(metaData.getURL()).thenReturn("jdbc:mysql://localhost/site");
        when(metaData.getDatabaseProductName()).thenReturn("MySQL");
        Connection connection = mock();
        when(connection.getMetaData()).thenReturn(metaData);
        DataSource dataSource = mock();
        when(dataSource.getConnection()).thenReturn(connection);

        var migrator = new ModuleMigrator(List.of(new ModuleMigrations("demo-module")), () -> dataSource);

        assertThat(catchThrowable(migrator::migrate))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("demo-module")
                .hasMessageContaining("MySQL");
    }
}
