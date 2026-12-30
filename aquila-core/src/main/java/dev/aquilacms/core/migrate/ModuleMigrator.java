package dev.aquilacms.core.migrate;

import dev.aquilacms.core.AquilaStartupException;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.springframework.boot.jdbc.DatabaseDriver;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Runs the migrations of every module that declares a {@link ModuleMigrations} bean, in the order of their names.
 *
 * <p>Each module gets a private Flyway with its own history table, so the site's own migrations are untouched. None of
 * them is a bean of type {@code Flyway}: Spring Boot's Flyway auto-configuration backs off when any such bean exists,
 * which would silently stop the site's migrations.
 */
public class ModuleMigrator {

    /** Sorted by name, which is the order they run in. */
    private final List<ModuleMigrations> modules;
    private final Supplier<DataSource> dataSource;

    /**
     * Sorts the modules by name and stops the startup if two share one.
     *
     * @param dataSource only asked when there is a module to migrate, so a site without one needs no single
     *     {@code DataSource}
     */
    public ModuleMigrator(Collection<ModuleMigrations> modules, Supplier<DataSource> dataSource) {
        this.modules = modules.stream().sorted(Comparator.comparing(ModuleMigrations::name)).toList();
        this.dataSource = dataSource;
        // Sorted, so two with one name are neighbours.
        for (int i = 1; i < this.modules.size(); i++) {
            String name = this.modules.get(i).name();
            if (name.equals(this.modules.get(i - 1).name())) {
                throw new AquilaStartupException("Two ModuleMigrations beans have the name \"" + name + "\", so they "
                        + "would share a folder and a history table; give each module its own name, or remove one "
                        + "bean");
            }
        }
    }

    /**
     * Runs every module's migrations, in the order of the modules' names. Spring calls it right after creating the
     * bean (it is the bean's {@code initMethod}). Without modules it does nothing and opens no connection.
     *
     * @throws AquilaStartupException if the database is neither PostgreSQL nor H2, a module has no files for it, or
     *     a migration fails
     */
    public void migrate() {
        if (modules.isEmpty()) {
            return;
        }
        DataSource database = dataSource.get();
        String vendor = detectVendor(database);
        // All are checked before any runs, so a module without files stops the startup with the database untouched.
        modules.forEach(module -> requireMigrationFiles(module, vendor));
        for (ModuleMigrations module : modules) {
            migrate(module, vendor, database);
        }
    }

    /** Runs one module's migrations with a Flyway of its own; a failure is reworded to name the module. */
    private static void migrate(ModuleMigrations module, String vendor, DataSource database) {
        String location = module.location(vendor);
        String historyTable = module.historyTable(vendor);
        try {
            Flyway.configure()
                    .dataSource(database)
                    .locations(location)
                    .table(historyTable)
                    // The database already holds the site's tables, or another module's; baseline lets Flyway adopt
                    // a non-empty schema. Version 0, so that the module's V1 still runs.
                    .baselineOnMigrate(true)
                    .baselineVersion("0")
                    // Flyway skips a file whose name it can't read, such as V1_init.sql with one underscore, and says
                    // nothing; Hibernate would then miss the table. This makes it an error naming the file.
                    .validateMigrationNaming(true)
                    .load()
                    .migrate();
        } catch (FlywayException e) {
            // Flyway names only the version, and every module has its own V1.
            throw failure("The migrations of module \"" + module.name() + "\" failed (files in " + location
                    + ", history table " + historyTable + "); Flyway's error below says which one and why. Fix the "
                    + "cause and start again; if a migration that already ran was edited, restore it and put the "
                    + "change in a new one", e);
        }
    }

    /**
     * Stops the startup unless the module has at least one {@code .sql} file for this database.
     * Flyway only logs a warning when a location is missing; the module's tables would then simply not be there.
     */
    private static void requireMigrationFiles(ModuleMigrations module, String vendor) {
        String location = module.location(vendor);
        // "classpath*:" searches every jar, as Flyway does; plain "classpath:" stops at the first folder it finds.
        String pattern = location.replaceFirst("classpath:", "classpath*:") + "/**/*.sql";
        boolean found;
        try {
            found = new PathMatchingResourcePatternResolver().getResources(pattern).length > 0;
        } catch (IOException e) {
            throw failure("Could not look for the migrations of module \"" + module.name() + "\" in " + location, e);
        }
        if (!found) {
            throw new AquilaStartupException("Module \"" + module.name() + "\" declares ModuleMigrations, but there "
                    + "are no .sql files in " + location + "; add its migrations there (for example V1__init.sql), or "
                    + "remove the bean");
        }
    }

    /**
     * Which database this is, {@code h2} or {@code postgresql}, told from the JDBC URL of a connection. Any other
     * database, or one that can't be reached, stops the startup.
     */
    private String detectVendor(DataSource database) {
        String url;
        String product;
        try (Connection connection = database.getConnection()) {
            url = connection.getMetaData().getURL();
            product = connection.getMetaData().getDatabaseProductName();
        } catch (SQLException e) {
            throw failure("Could not read which database this is, to run the migrations of " + names()
                    + "; check the spring.datasource settings", e);
        }
        String vendor = DatabaseDriver.fromJdbcUrl(url).getId();
        if (!vendor.equals("postgresql") && !vendor.equals("h2")) {
            throw new AquilaStartupException("The migrations of " + names() + " support PostgreSQL and H2, but this "
                    + "database is " + product + "; use one of those, or remove the module");
        }
        return vendor;
    }

    /** The modules' names, as an error message refers to them. */
    private String names() {
        return "ModuleMigrations " + modules.stream().map(ModuleMigrations::name).toList();
    }

    /** An {@link AquilaStartupException} with a cause, which its constructor doesn't take. */
    private static AquilaStartupException failure(String message, Exception cause) {
        var failure = new AquilaStartupException(message);
        failure.initCause(cause);
        return failure;
    }
}
