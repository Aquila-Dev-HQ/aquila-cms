package dev.aquilacms.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.coreapp.gadgets.base.AbstractGadget;
import com.example.coreapp.gadgets.base.DefaultGadget;
import com.example.coreapp.gadgets.kept.KeptApp;
import com.example.coreapp.gadgets.replaced.GadgetExtra;
import com.example.coreapp.gadgets.unused.UnusedGadgetsApp;
import com.example.coreapp.plain.Widget;
import com.example.coreapp.gadgets.replaced.ReplacedApp;
import com.example.coreapp.gadgets.replaced.SiteGadget;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Starts whole apps (not {@code @SpringBootTest}) because each case needs a different entity scan.
 * Each app gets its own in-memory database so the table checks cannot see the other app's tables.
 */
class DefaultEntityIT {

    private static ConfigurableApplicationContext start(Class<?> app) {
        return DocsAssertions.start(app);
    }

    private static boolean managed(ConfigurableApplicationContext ctx, Class<?> type) {
        return ctx.getBean(EntityManagerFactory.class).getMetamodel().getEntities().stream()
                .anyMatch(e -> e.getJavaType() == type);
    }

    private static int tables(ConfigurableApplicationContext ctx, String name) {
        return ctx.getBean(JdbcTemplate.class).queryForObject(
                "select count(*) from INFORMATION_SCHEMA.TABLES where TABLE_NAME = ?", Integer.class, name);
    }

    /** The shared test database holds other tests' tables, which closing one of these apps would drop. */
    @Test
    void eachAppHasItsOwnDatabase() {
        try (var ctx = start(KeptApp.class)) {
            assertThat(ctx.getEnvironment().getProperty("spring.datasource.url")).doesNotContain("mem:core");
        }
    }

    @Test
    void keptAppUsesDefault() {
        try (var ctx = start(KeptApp.class)) {
            assertThat(managed(ctx, DefaultGadget.class)).isTrue();
            assertThat(tables(ctx, "DEFAULT_GADGET")).isEqualTo(1);
            assertThat(ctx.getBean(EntityRegistry.class).activeClass(AbstractGadget.class)).isEqualTo(DefaultGadget.class);
        }
    }

    /** Keeping no entity for a base is the site's right, as long as nothing it keeps points at the base. */
    @Test
    void appThatKeepsNoEntityForAnUnusedBaseStarts() {
        try (var ctx = start(UnusedGadgetsApp.class)) {
            assertThat(managed(ctx, DefaultGadget.class)).isFalse();
            assertThat(managed(ctx, Widget.class)).isTrue();
            assertThat(tables(ctx, "DEFAULT_GADGET")).isZero();
            assertThatThrownBy(() -> ctx.getBean(EntityRegistry.class).activeClass(AbstractGadget.class))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void replacedAppDropsDefault() {
        try (var ctx = start(ReplacedApp.class)) {
            assertThat(managed(ctx, SiteGadget.class)).isTrue();
            assertThat(managed(ctx, DefaultGadget.class)).isFalse();
            assertThat(tables(ctx, "SITE_GADGET")).isEqualTo(1);
            assertThat(tables(ctx, "DEFAULT_GADGET")).isZero();

            // The metamodel no longer holds the default, yet the registry still maps the base to SiteGadget
            // and resolves the extension of the base to it (the filter's answer is merged in).
            var registry = ctx.getBean(EntityRegistry.class);
            assertThat(registry.activeClass(AbstractGadget.class)).isEqualTo(SiteGadget.class);
            assertThat(registry.extensionsOf(AbstractGadget.class)).singleElement().satisfies(i -> {
                assertThat(i.extensionClass()).isEqualTo(GadgetExtra.class);
                assertThat(i.target()).isEqualTo(SiteGadget.class);
            });
        }
    }
}
