package dev.aquilacms.cms.admin;

import dev.aquilacms.core.AquilaStartupException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;

/**
 * The URLs of the admin bundles that modules declare with an {@link AdminPlugin} bean. The admin app gets them from
 * /cms/api/admin/config and loads them in this order. The files themselves are served by AdminPageConfiguration's
 * resource handler, whichever jar they are in.
 *
 * <p>The list is worked out once, in the constructor. Spring creates this bean while it starts, so a missing script
 * stops the application instead of the first visit.
 */
public class AdminPlugins {

    private static final String CLASSPATH_ROOT = "META-INF/resources";
    private static final String URL_ROOT = "/cms/admin/plugins/";

    private final List<String> urls;

    // ObjectProvider is "every bean of this type, possibly none", fetched when asked. A site without modules has no
    // AdminPlugin at all, and that must not be an error.
    /**
     * Works out the URLs, the plugins in the order of their names. Throws an {@link AquilaStartupException} for a
     * plugin whose {@code plugin.js} is not on the classpath; {@code plugin.css} is optional.
     */
    public AdminPlugins(ObjectProvider<AdminPlugin> plugins) {
        List<String> found = new ArrayList<>();
        // distinct: two beans with one name mean the same files, and a script that ran twice would register its screens
        // twice. (AdminPlugin is a record, so equal names make equal objects.)
        plugins.stream().distinct().sorted(Comparator.comparing(AdminPlugin::name)).forEach(plugin -> {
            String folder = URL_ROOT + plugin.name() + "/";
            if (exists(folder + "plugin.css")) {
                found.add(folder + "plugin.css");
            }
            if (!exists(folder + "plugin.js")) {
                throw new AquilaStartupException("The admin plugin \"" + plugin.name() + "\" has no script at "
                        + CLASSPATH_ROOT + folder + "plugin.js on the classpath. Build the module's admin bundle into "
                        + "that file, or remove the AdminPlugin bean");
            }
            found.add(folder + "plugin.js");
        });
        this.urls = List.copyOf(found);
    }

    /**
     * The bundle URLs in the order to load them: plugin by plugin, a plugin's stylesheet (if any) before its script.
     */
    public List<String> urls() {
        return urls;
    }

    // A file's URL is its path below META-INF/resources, so one string gives both.
    private static boolean exists(String url) {
        return new ClassPathResource(CLASSPATH_ROOT + url).exists();
    }
}
