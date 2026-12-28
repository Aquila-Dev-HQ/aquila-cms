package dev.aquilacms.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.corefixtures.AbstractThing;
import com.example.corefixtures.DefaultThing;
import com.example.corefixtures.ExtensionFixtures.*;
import com.example.corefixtures.SiteThing;
import dev.aquilacms.core.entity.AssociationKind;
import dev.aquilacms.core.entity.AssociationRetarget;
import dev.aquilacms.core.entity.DefaultEntityResolver;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hibernate.Version;
import org.junit.jupiter.api.Test;

/** Plain unit test: the registry only reads annotations and fields, so it is built without Hibernate. */
class EntityRegistryTest {

    private static EntityRegistry registry(Class<?>... classes) {
        return EntityRegistry.of(List.of(classes), null);
    }

    @Test
    void extensionResolvedToActiveClass() {
        // SiteThing is the only concrete class under AbstractThing; a filter would have removed the default.
        var withFilter = EntityRegistry.of(List.of(SiteThing.class, ThingExtra.class),
                DefaultEntityResolver.resolve(List.of(DefaultThing.class, SiteThing.class)), null);

        assertThat(withFilter.extensionsOf(SiteThing.class)).singleElement().satisfies(i -> {
            assertThat(i.extensionClass()).isEqualTo(ThingExtra.class);
            assertThat(i.target()).isEqualTo(SiteThing.class);
            assertThat(i.targetField().getName()).isEqualTo("target");
        });
        assertThat(withFilter.extensionsOf(AbstractThing.class)).hasSize(1);
        assertThat(withFilter.activeClass(AbstractThing.class)).isEqualTo(SiteThing.class);
        assertThat(withFilter.isExtension(ThingExtra.class)).isTrue();
        assertThat(withFilter.modelEntities()).containsExactly(SiteThing.class);
    }

    @Test
    void baseUnknownWithoutFilterAnswerFails() {
        // The metamodel alone holds only SiteThing, so AbstractThing is not known as a replaceable base.
        assertThatThrownBy(() -> registry(SiteThing.class, ThingExtra.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(ThingExtra.class.getName());
    }

    @Test
    void extensionOfConcreteDefaultThatWasReplacedFails() {
        var resolution = DefaultEntityResolver.resolve(List.of(DefaultThing.class, SiteThing.class));

        assertThatThrownBy(() -> EntityRegistry.of(List.of(SiteThing.class, DefaultThingExtra.class), resolution, null))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("has been replaced")
                .hasMessageContaining(SiteThing.class.getName());
    }

    @Test
    void extensionOfKeptDefaultWorks() {
        var r = registry(DefaultThing.class, DefaultThingExtra.class);

        assertThat(r.extensionsOf(DefaultThing.class)).hasSize(1);
        assertThat(r.activeClass(AbstractThing.class)).isEqualTo(DefaultThing.class);
        assertThat(r.activeClass(DefaultThing.class)).isEqualTo(DefaultThing.class);
    }

    @Test
    void replacedDefaultStillPresentFails() {
        assertThatThrownBy(() -> registry(DefaultThing.class, SiteThing.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(DefaultThing.class.getName())
                .hasMessageContaining("An EntityManagerFactory or list of managed types defined by the application");
    }

    @Test
    void extensionNotExtendingModelFails() {
        assertThatThrownBy(() -> registry(Gizmo.class, NotAModel.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(NotAModel.class.getName());
    }

    @Test
    void targetNotAnEntityFails() {
        assertThatThrownBy(() -> registry(Gizmo.class, ExtraOfUnmanaged.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(ExtraOfUnmanaged.class.getName())
                .hasMessageContaining(OtherModel.class.getName());
    }

    @Test
    void missingMapsIdFieldFails() {
        assertThatThrownBy(() -> registry(Gizmo.class, NoMapsIdField.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(NoMapsIdField.class.getName());
    }

    @Test
    void twoMapsIdFieldsFail() {
        assertThatThrownBy(() -> registry(Gizmo.class, TwoMapsIdFields.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(TwoMapsIdFields.class.getName());
    }

    @Test
    void extensionOfExtensionFails() {
        assertThatThrownBy(() -> registry(Gizmo.class, GizmoExtra.class, ExtraOfExtra.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(ExtraOfExtra.class.getName())
                .hasMessageContaining("itself an extension");
    }

    @Test
    void extensionsOrdered() {
        var r = registry(Gizmo.class, OrderA.class, OrderB.class, OrderZ.class);

        assertThat(r.extensionsOf(Gizmo.class)).extracting(ExtensionInfo::extensionClass)
                .containsExactly(OrderZ.class, OrderA.class, OrderB.class);
    }

    @Test
    void activeClassOfUnknownFails() {
        var r = registry(Gizmo.class);

        assertThatThrownBy(() -> r.activeClass(OtherModel.class)).isInstanceOf(IllegalArgumentException.class);
        assertThat(r.modelEntities()).containsExactly(Gizmo.class);
    }

    @Test
    void entityClassesIncludesEverythingMapped() {
        // modelEntities() hides non-Models and extensions; entityClasses() reports them all.
        var r = registry(Gizmo.class, GizmoExtra.class, String.class);

        assertThat(r.entityClasses()).containsExactlyInAnyOrder(Gizmo.class, GizmoExtra.class, String.class);
        assertThat(r.modelEntities()).containsExactly(Gizmo.class);
    }

    /** What the startup plan holds when SiteThing replaces DefaultThing. */
    private static final DefaultEntityResolver.Resolution REPLACED =
            DefaultEntityResolver.resolve(List.of(DefaultThing.class, SiteThing.class));

    private static AssociationRetarget retarget(Class<?> declaring, Class<?> target) {
        try {
            return new AssociationRetarget(declaring, declaring.getDeclaredField("target"),
                    AssociationKind.ONE_TO_ONE, target);
        } catch (NoSuchFieldException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void acceptsBaseTypedLink() {
        var r = EntityRegistry.of(List.of(SiteThing.class, BaseTypedExtra.class), REPLACED,
                List.of(retarget(BaseTypedExtra.class, SiteThing.class)), null);

        assertThat(r.extensionsOf(AbstractThing.class)).singleElement().satisfies(i -> {
            assertThat(i.target()).isEqualTo(SiteThing.class);
            assertThat(i.targetField().getType()).isEqualTo(AbstractThing.class);
        });

        // Only the plan makes it valid: unplanned, Hibernate would be left with a class that has no table.
        assertThatThrownBy(() -> EntityRegistry.of(List.of(SiteThing.class, BaseTypedExtra.class), REPLACED, null))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("found 0");
    }

    @Test
    void acceptsTargetEntityLink() {
        var r = EntityRegistry.of(List.of(SiteThing.class, TargetEntityExtra.class), REPLACED, List.of(), null);

        assertThat(r.extensionsOf(SiteThing.class)).extracting(ExtensionInfo::extensionClass)
                .containsExactly(TargetEntityExtra.class);
    }

    @Test
    void extensionOfBaseWithNoKeptEntityFails() {
        var noneKept = new DefaultEntityResolver.Resolution(Set.of(DefaultThing.class, SiteThing.class), Map.of(),
                Map.of(AbstractThing.class, "Nothing is kept."));

        for (Class<?> ext : List.of(BaseTypedExtra.class, DefaultThingExtra.class)) {
            assertThatThrownBy(() -> EntityRegistry.of(List.of(Gizmo.class, ext), noneKept, null))
                    .isInstanceOf(AquilaStartupException.class)
                    .hasMessageStartingWith(ext.getName() + " extends ")
                    .hasMessageEndingWith(". Nothing is kept.");
        }
        // Without such an extension the registry is built, and simply has no class for the base.
        assertThat(EntityRegistry.of(List.of(Gizmo.class), noneKept, null).modelEntities()).containsExactly(Gizmo.class);
    }

    @Test
    void acceptsInheritedLink() {
        var r = EntityRegistry.of(List.of(SiteThing.class, InheritedLinkExtra.class), REPLACED,
                List.of(retarget(ThingExtraBase.class, SiteThing.class)), null);

        assertThat(r.extensionsOf(SiteThing.class)).singleElement().satisfies(i -> {
            assertThat(i.extensionClass()).isEqualTo(InheritedLinkExtra.class);
            assertThat(i.targetField().getDeclaringClass()).isEqualTo(ThingExtraBase.class);
        });
    }

    @Test
    void rejectsUnrelatedType() {
        for (Class<?> ext : List.of(UnrelatedLinkExtra.class, UnrelatedTargetEntityExtra.class)) {
            assertThatThrownBy(() -> EntityRegistry.of(List.of(SiteThing.class, Gizmo.class, ext), REPLACED,
                    List.of(), null))
                    .isInstanceOf(AquilaStartupException.class)
                    .hasMessageContainingAll(ext.getName(), "found 0");
        }
    }

    @Test
    void messageNamesBothTypes() {
        assertThatThrownBy(() -> EntityRegistry.of(List.of(SiteThing.class, Gizmo.class, UnrelatedLinkExtra.class),
                REPLACED, List.of(), null))
                .hasMessage(UnrelatedLinkExtra.class.getName() + " needs exactly one @OneToOne @MapsId field of type "
                        + SiteThing.class.getName() + " or " + AbstractThing.class.getName() + " (found 0)");

        // @Extends names a plain entity: there is no base to offer.
        assertThatThrownBy(() -> registry(Gizmo.class, NoMapsIdField.class))
                .hasMessage(NoMapsIdField.class.getName() + " needs exactly one @OneToOne @MapsId field of type "
                        + Gizmo.class.getName() + " (found 0)");
    }

    @Test
    void postBootCheckFailsWhenMetamodelDisagrees() {
        // The link is declared on a mapped superclass, so it is the entity below it that Hibernate is asked about.
        List<Class<?>> classes = List.of(SiteThing.class, Gizmo.class, InheritedLinkExtra.class);
        var retargets = List.of(retarget(ThingExtraBase.class, SiteThing.class));

        EntityRegistry.of(classes, REPLACED, retargets, null, (entity, attribute) -> {
            assertThat(entity).isEqualTo(InheritedLinkExtra.class);
            assertThat(attribute).isEqualTo("target");
            return SiteThing.class;
        });

        assertThatThrownBy(() -> EntityRegistry.of(classes, REPLACED, retargets, null, (e, a) -> AbstractThing.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("Hibernate did not retarget " + ThingExtraBase.class.getName() + ".target to "
                                + SiteThing.class.getName(),
                        InheritedLinkExtra.class.getName(), AbstractThing.class.getName(),
                        Version.getVersionString(), "https://docs.aquila-cms.dev/further/limits");

        // Hibernate not knowing the attribute at all is no better.
        assertThatThrownBy(() -> EntityRegistry.of(classes, REPLACED, retargets, null, (e, a) -> null))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("Hibernate did not retarget");
    }

    /** The plan's answer when a host filter keeps the default and drops the site's replacement. */
    private static final DefaultEntityResolver.Resolution DEFAULT_CHOSEN = new DefaultEntityResolver.Resolution(
            Set.of(SiteThing.class), Map.of(AbstractThing.class, DefaultThing.class));

    @Test
    void acceptsDefaultThatAHostFilterChose() {
        List<Class<?>> classes = List.of(DefaultThing.class, BaseTypedExtra.class);
        var retargets = List.of(retarget(BaseTypedExtra.class, DefaultThing.class));

        var r = EntityRegistry.of(classes, DEFAULT_CHOSEN, retargets, null);
        assertThat(r.activeClass(AbstractThing.class)).isEqualTo(DefaultThing.class);
        assertThat(r.extensionsOf(DefaultThing.class)).hasSize(1);

        // Why the registry needs the plan's answer: the resolver's own ignores the host's choice.
        assertThatThrownBy(() -> EntityRegistry.of(classes, REPLACED, retargets, null))
                .hasMessageContainingAll(DefaultThing.class.getName(), "still managed",
                        "An EntityManagerFactory or list of managed types defined by the application lists it")
                .hasMessageNotContaining("ManagedClassNameFilter");
    }

    @Test
    void replacementTheHostFilterDroppedButStillPresentFails() {
        assertThatThrownBy(() -> EntityRegistry.of(List.of(SiteThing.class), DEFAULT_CHOSEN, null))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll(SiteThing.class.getName(), "still managed", "ManagedClassNameFilter")
                .hasMessageNotContaining("is a @DefaultEntity");
    }
}
