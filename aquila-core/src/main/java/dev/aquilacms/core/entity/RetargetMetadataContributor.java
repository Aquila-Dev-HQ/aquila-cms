package dev.aquilacms.core.entity;

import dev.aquilacms.core.AquilaStartupException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.classloading.spi.ClassLoaderService;
import org.hibernate.boot.spi.MetadataSourcesContributor;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.engine.config.spi.ConfigurationService;

/**
 * Hibernate's side of the retargeting: gives Hibernate the plan as one more {@code orm.xml}, built in memory
 * (see {@link RetargetOrmXml}).
 *
 * <p>When it runs: Hibernate starts in two steps. It first collects its sources (the entity classes and XML files),
 * then binds them, which means working out every table, column and foreign key. It calls this hook during the first
 * step, so our XML counts like any other mapping file. Later would be too late, because binding fails on the first
 * association typed with a class that has no table.
 *
 * <p>How Hibernate finds it: through Java's {@code ServiceLoader}, not Spring. The class is named in a file in
 * {@code META-INF/services}, and Hibernate creates it with its no-argument constructor. Spring therefore can't
 * inject the plan. It arrives as the setting {@link AssociationRetarget#SETTING} and is read back from
 * {@link ConfigurationService}, which holds the settings Hibernate was started with.
 *
 * <p>The file is on the classpath of every application that uses Aquila, so Hibernate calls this class each time it
 * starts there, including for a second database that Aquila knows nothing about. Without the setting (nothing to
 * retarget, or Hibernate not started by Boot) it does nothing.
 */
public final class RetargetMetadataContributor implements MetadataSourcesContributor {

    /**
     * Adds the generated orm.xml to Hibernate's sources, or nothing when no plan was passed in the settings.
     *
     * @throws AquilaStartupException if there is a plan but the application switched XML mappings off
     */
    @Override
    public void contribute(MetadataSources metadataSources) {
        var services = metadataSources.getServiceRegistry();
        // getService gives null for a missing service, where requireService throws. An application that starts
        // Hibernate by hand (new Configuration(), say) gets here before the settings service exists. Boot's way of
        // starting Hibernate always has it, so without it there is no plan to apply.
        var settings = services.getService(ConfigurationService.class);
        if (settings == null) {
            return;
        }
        String plan = settings.getSetting(AssociationRetarget.SETTING, Object::toString);
        if (plan == null) {
            return;
        }
        // Hibernate's own loader finds the classes, so they are the same Class objects it is about to map.
        ClassLoaderService classLoader = services.requireService(ClassLoaderService.class);
        List<AssociationRetarget> retargets = AssociationRetarget.decode(plan, classLoader::classForName);
        if (retargets.isEmpty()) {
            return;
        }
        // The setting may be a String or a Boolean, depending on who set it. Absent means true, as in Hibernate.
        boolean xmlEnabled = settings.getSetting(AvailableSettings.XML_MAPPING_ENABLED,
                value -> Boolean.parseBoolean(value.toString()), true);
        if (!xmlEnabled) {
            // Hibernate would skip our XML without a word, then fail on the associations with an unrelated message.
            throw new AquilaStartupException("Associations typed with a replaceable base need "
                    + AvailableSettings.XML_MAPPING_ENABLED + " left on, because Aquila points them at the active "
                    + "class through a generated orm.xml, but this application sets it to false. Remove that setting, "
                    + "or type these fields with a concrete entity: " + names(retargets));
        }
        String xml = RetargetOrmXml.toXml(retargets);
        // The JDK's XML writer declares the document as UTF-8, so the bytes must be UTF-8 too.
        metadataSources.addInputStream(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /** The planned fields as {@code Class.field}, comma-separated, for an error message. */
    private static String names(List<AssociationRetarget> retargets) {
        return retargets.stream().map(r -> r.declaringClass().getName() + "." + r.field().getName())
                .collect(Collectors.joining(", "));
    }
}
