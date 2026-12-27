package dev.aquilacms.core;

import com.example.coreapp.docs.kept.KeptDocsApp;
import com.example.coreapp.docs.replaced.ReplacedDocsApp;
import dev.aquilacms.core.DocsAssertions.ActiveDoc;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Proves what Aquila's retargeting relies on: when an {@code orm.xml} (JPA's XML alternative to annotations)
 * gives an association a new {@code target-entity}, the field's other annotations keep working without being
 * repeated there ({@code @JoinColumn}, {@code @JoinTable}, {@code @OrderColumn}, {@code @OrderBy}, {@code @MapsId}).
 * The XML here is written by hand, so a failure means Hibernate changed, not Aquila.
 *
 * <p>Aquila's own auto-configuration is switched off for the same reason: it would add its generated XML for
 * the same fields next to the hand-written file. (Boot does not load an excluded auto-configuration, although
 * its jar is on the classpath.) One consequence: nothing filters out the replaced default, so in the
 * replaced app both {@code DefaultDoc} and {@code SiteDoc} are mapped. The associations must still all point
 * at {@code SiteDoc}, which is what the tests check.
 */
class RetargetContractIT {

    /** The two apps, each with the class that every {@code AbstractDoc} association must point at. */
    enum App {
        KEPT(KeptDocsApp.class, "kept", ActiveDoc.DEFAULT),
        REPLACED(ReplacedDocsApp.class, "replaced", ActiveDoc.SITE);

        final Class<?> appClass;
        final String xml;
        final ActiveDoc active;

        App(Class<?> appClass, String xml, ActiveDoc active) {
            this.appClass = appClass;
            this.xml = xml;
            this.active = active;
        }

        ConfigurableApplicationContext start() {
            return DocsAssertions.start(appClass,
                    "spring.autoconfigure.exclude=dev.aquilacms.core.config.AquilaCoreAutoConfiguration",
                    "spring.jpa.mapping-resources=retarget-contract/" + xml + "-orm.xml");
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
}
