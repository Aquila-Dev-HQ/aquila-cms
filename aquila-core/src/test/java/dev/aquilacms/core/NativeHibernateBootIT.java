package dev.aquilacms.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.coreapp.plain.Widget;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;

/**
 * Hibernate started by hand, without Spring or JPA, as a site or library may do for a second database. Hibernate
 * calls every contributor it finds on the classpath, so Aquila's runs here too, and it must change nothing.
 *
 * <p>Both ways of starting it are tested because in both the contributor can't see Hibernate's settings, whereas
 * in a Boot application it can.
 */
class NativeHibernateBootIT {

    private final String url = "jdbc:h2:mem:" + UUID.randomUUID();

    @Test
    void configurationBootStarts() {
        try (SessionFactory factory = new Configuration()
                .addAnnotatedClass(Widget.class)
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory()) {
            assertSavesAWidget(factory);
        }
    }

    @Test
    void metadataSourcesBootStarts() {
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.url", url)
                .applySetting("hibernate.hbm2ddl.auto", "create-drop")
                .build();
        // Closing the factory closes the registry too, but only if the factory was built.
        try (registry; SessionFactory factory = new MetadataSources()
                .addAnnotatedClass(Widget.class)
                .buildMetadata(registry)
                .buildSessionFactory()) {
            assertSavesAWidget(factory);
        }
    }

    private static void assertSavesAWidget(SessionFactory factory) {
        Widget widget = new Widget();
        widget.setName("w");
        factory.inTransaction(session -> session.persist(widget));
        factory.inTransaction(session ->
                assertThat(session.find(Widget.class, widget.getId()).getName()).isEqualTo("w"));
    }
}
