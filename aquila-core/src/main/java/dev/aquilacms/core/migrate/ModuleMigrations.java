package dev.aquilacms.core.migrate;

import dev.aquilacms.core.AquilaStartupException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Says that a module ships its own database migrations. The module declares one bean of this type in its
 * auto-configuration, and puts its files in {@code db/<name>/h2} and {@code db/<name>/postgresql} on the classpath,
 * named as Flyway expects ({@code V1__init.sql}). {@link ModuleMigrator} runs them before Hibernate starts.
 *
 * <p>Prefer a {@code static} {@code @Bean} method. This bean is needed before Hibernate, and a static method can be
 * called without first creating the configuration class around it. A non-static method works too, unless that class
 * itself needs Hibernate (an {@code EntityManagerFactory}, a repository): then startup stops and says so.
 *
 * <p>Modules run in the order of their names, and each has its own history table, so two modules can both have a V1.
 *
 * @param name lower-case letters, digits and hyphens, for example {@code my-module}; not {@code cms}. It names the
 *     folder and the history table, so changing it after a release would run every migration again.
 */
public record ModuleMigrations(String name) {

    private static final Pattern VALID_NAME = Pattern.compile("[a-z0-9-]+");
    /** The CMS's own migrations run outside this mechanism, with the history table this name would give. */
    private static final String CMS = "cms";

    /** Refuses a name that is missing, malformed or reserved, so a wrong declaration stops the startup. */
    public ModuleMigrations {
        if (name == null || !VALID_NAME.matcher(name).matches()) {
            throw new AquilaStartupException("ModuleMigrations has the name \"" + name
                    + "\"; use only lower-case letters, digits and hyphens, for example \"my-module\"");
        }
        if (name.equals(CMS)) {
            throw new AquilaStartupException("ModuleMigrations has the name \"" + CMS + "\", which is reserved: its "
                    + "history table would be cms_flyway_history, the CMS's own; choose another name, for example "
                    + "\"my-module\"");
        }
    }

    /** Where the module's files for one database are. The vendor is {@code h2} or {@code postgresql}. */
    public String location(String vendor) {
        return "classpath:db/" + name + "/" + vendor;
    }

    /**
     * The table in which Flyway notes what it has run, so that no migration runs twice. Flyway quotes this
     * name as written. H2 folds unquoted names to UPPER case and PostgreSQL to lower case, so it matches each;
     * otherwise a plain {@code select} from the table wouldn't find it.
     */
    public String historyTable(String vendor) {
        String table = name.replace('-', '_') + "_flyway_history";
        return vendor.equals("h2") ? table.toUpperCase(Locale.ROOT) : table;
    }
}
