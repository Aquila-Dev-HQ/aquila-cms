package dev.aquilacms.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import com.example.coreapp.docs.base.AbstractDoc;
import com.example.coreapp.docs.base.DefaultDoc;
import com.example.coreapp.docs.dropfilter.DropSeoDocsApp;
import com.example.coreapp.docs.extras.Crate;
import com.example.coreapp.docs.extras.ExtrasDocsApp;
import com.example.coreapp.docs.hostfilter.HostFilterDocsApp;
import com.example.coreapp.docs.hosttypes.HostTypesDocsApp;
import com.example.coreapp.docs.keepdefault.KeepDefaultDocsApp;
import com.example.coreapp.docs.kept.KeptDocsApp;
import com.example.coreapp.docs.module.DocNote;
import com.example.coreapp.docs.module.DocSeo;
import com.example.coreapp.docs.module.Rack;
import com.example.coreapp.docs.module.Shelf;
import com.example.coreapp.docs.replaced.ReplacedDocsApp;
import com.example.coreapp.docs.replaced.SiteDoc;
import dev.aquilacms.core.DocsAssertions.ActiveDoc;
import dev.aquilacms.core.entity.AssociationRetarget;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Type;
import java.util.List;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The whole feature through Aquila itself: the same module classes, started by apps that keep or replace the
 * default, with no XML and no setting of their own. {@link RetargetContractIT} makes the same assertions on
 * handwritten XML; if only this class fails the fault is Aquila's, if both fail Hibernate has changed.
 */
class AssociationRetargetIT {

    /** The apps, each with the class that every {@code AbstractDoc} association must point at. */
    enum App {
        KEPT(KeptDocsApp.class, ActiveDoc.DEFAULT),
        REPLACED(ReplacedDocsApp.class, ActiveDoc.SITE),
        HOST_FILTER(HostFilterDocsApp.class, ActiveDoc.SITE);

        final Class<?> appClass;
        final ActiveDoc active;

        App(Class<?> appClass, ActiveDoc active) {
            this.appClass = appClass;
            this.active = active;
        }

        ConfigurableApplicationContext start() {
            return DocsAssertions.start(appClass);
        }
    }

    @ParameterizedTest
    @EnumSource
    void metamodelTargetsActiveClass(App app) {
        try (var ctx = app.start()) {
            DocsAssertions.assertMetamodelTargets(ctx, app.active);
        }
    }

    @ParameterizedTest
    @EnumSource
    void sharedMappedSuperclassRetargetsBothEntities(App app) {
        try (var ctx = app.start()) {
            DocsAssertions.assertSharedMappedSuperclassTargets(ctx, app.active);
        }
    }

    @ParameterizedTest
    @EnumSource
    void foreignKeysPointAtActiveTable(App app) {
        try (var ctx = app.start()) {
            DocsAssertions.assertForeignKeys(ctx, app.active);
        }
    }

    @ParameterizedTest
    @EnumSource
    void saveFindAndJoin(App app) {
        try (var ctx = app.start()) {
            DocsAssertions.assertSaveFindAndJoin(ctx, app.active);
        }
    }

    @ParameterizedTest
    @EnumSource
    void inverseOneToManyReadsBack(App app) {
        try (var ctx = app.start()) {
            DocsAssertions.assertInverseOneToManyReadsBack(ctx, app.active);
        }
    }

    @ParameterizedTest
    @EnumSource
    void twoExtensionsOnOneBase(App app) {
        try (var ctx = app.start()) {
            assertThat(ctx.getBean(EntityRegistry.class).extensionsOf(AbstractDoc.class))
                    .extracting(ExtensionInfo::extensionClass, ExtensionInfo::target)
                    .containsExactly(tuple(DocSeo.class, app.active.type()), tuple(DocNote.class, app.active.type()));
        }
    }

    /** A base-typed field on a mapped superclass outside the entity scan, which Hibernate maps all the same. */
    @Test
    void mappedSuperclassOutsideTheScanIsRetargeted() {
        try (var ctx = DocsAssertions.start(ExtrasDocsApp.class)) {
            var emf = ctx.getBean(EntityManagerFactory.class);
            assertThat(DocsAssertions.targetType(emf, Crate.class, "stamp")).isEqualTo(SiteDoc.class);

            var jdbc = ctx.getBean(JdbcTemplate.class);
            assertThat(DocsAssertions.fkTarget(jdbc, "crate", "stamp_doc_id")).isEqualTo(ActiveDoc.SITE.table());

            // The rest of the site is untouched by the extra entity.
            DocsAssertions.assertMetamodelTargets(ctx, ActiveDoc.SITE);
        }
    }

    /** The filter's answer must reach the plan, Hibernate and the registry alike, though Aquila's would differ. */
    @Test
    void subclassedFilterKeepingTheDefaultBootsAndTargetsIt() {
        try (var ctx = DocsAssertions.start(KeepDefaultDocsApp.class)) {
            DocsAssertions.assertMetamodelTargets(ctx, ActiveDoc.DEFAULT);
            DocsAssertions.assertSharedMappedSuperclassTargets(ctx, ActiveDoc.DEFAULT);
            DocsAssertions.assertForeignKeys(ctx, ActiveDoc.DEFAULT);
            DocsAssertions.assertSaveFindAndJoin(ctx, ActiveDoc.DEFAULT);
            assertThat(ctx.getBean(EntityRegistry.class).activeClass(AbstractDoc.class)).isEqualTo(DefaultDoc.class);
        }
    }

    /**
     * The generated orm.xml must not name an entity the site keeps from Hibernate, whether by a filter or by its own
     * list of classes: Hibernate would map it after all, and expect a table for it.
     */
    @ParameterizedTest
    @ValueSource(classes = {DropSeoDocsApp.class, HostTypesDocsApp.class})
    void entityTheHostLeavesOutStaysUnmapped(Class<?> app) {
        try (var ctx = DocsAssertions.start(app)) {
            var emf = ctx.getBean(EntityManagerFactory.class);
            assertThat(emf.getMetamodel().getEntities()).<Class<?>>extracting(Type::getJavaType)
                    .as("DocSeo is left out")
                    .containsExactlyInAnyOrder(SiteDoc.class, Shelf.class, Rack.class, DocNote.class);

            // Everything that is mapped still points at the live class.
            DocsAssertions.assertSharedMappedSuperclassTargets(ctx, ActiveDoc.SITE);
            DocsAssertions.assertInverseOneToManyReadsBack(ctx, ActiveDoc.SITE);
            assertThat(DocsAssertions.targetType(emf, SiteDoc.class, "parent")).isEqualTo(SiteDoc.class);
            assertThat(DocsAssertions.targetType(emf, DocNote.class, "target")).isEqualTo(SiteDoc.class);
            for (String attribute : List.of("featured", "cover", "docs", "tagged", "contents", "pinned")) {
                assertThat(DocsAssertions.targetType(emf, Shelf.class, attribute)).as(attribute)
                        .isEqualTo(SiteDoc.class);
            }
        }
    }

    @Test
    void settingReachesHibernate() {
        try (var ctx = App.KEPT.start()) {
            assertThat(ctx.getBean(EntityManagerFactory.class).getProperties().get(AssociationRetarget.SETTING))
                    .asInstanceOf(InstanceOfAssertFactories.STRING).isNotBlank();
        }
    }

    @Test
    void xmlMappingDisabledFailsClearly() {
        Throwable failure = catchThrowable(() -> DocsAssertions.start(KeptDocsApp.class,
                "spring.jpa.properties.hibernate.xml_mapping_enabled=false").close());

        assertThat(failure).rootCause().isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("xml_mapping_enabled")
                .hasMessageContaining(Shelf.class.getName() + ".cover");
    }
}
