package dev.aquilacms.cms.admin;

import dev.aquilacms.core.AquilaStartupException;
import java.util.regex.Pattern;

/**
 * Says that a module ships its own screens for the admin app. The module declares one bean of this type in its
 * auto-configuration (the class of bean definitions that Spring Boot loads from the module's jar), and puts its built
 * files in {@code META-INF/resources/cms/admin/plugins/<name>/}: {@code plugin.js}, and optionally {@code plugin.css}.
 *
 * <p>A bean, not a scan of the classpath: a module that is switched off is still on the classpath, but its
 * auto-configuration does not run, so its bean is absent and its screens are not offered.
 *
 * @param name lower-case letters, digits and hyphens, for example {@code my-module}. It names the folder and appears in
 *     the bundle's URLs.
 */
public record AdminPlugin(String name) {

    private static final Pattern VALID_NAME = Pattern.compile("[a-z0-9-]+");

    /**
     * Refuses a name that could not be a folder and a URL segment; the {@link AquilaStartupException} stops the
     * startup.
     */
    public AdminPlugin {
        if (name == null || !VALID_NAME.matcher(name).matches()) {
            throw new AquilaStartupException("AdminPlugin has the name \"" + name
                    + "\"; use only lower-case letters, digits and hyphens, for example \"my-module\"");
        }
    }
}
