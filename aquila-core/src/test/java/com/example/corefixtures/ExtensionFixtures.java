package com.example.corefixtures;

import dev.aquilacms.core.Extends;
import dev.aquilacms.core.Model;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;

/**
 * Plain fixtures for the registry unit test (no JPA runs; only annotations and fields are read).
 * Nested so one file holds the many small variants, each breaking exactly one rule.
 */
public final class ExtensionFixtures {

    private ExtensionFixtures() {
    }

    /** A plain Model entity to extend. */
    @Entity
    public static class Gizmo extends Model {
    }

    /** Extends the replaceable base: applies to whichever class is active (here SiteThing). */
    @Entity
    @Extends(AbstractThing.class)
    public static class ThingExtra extends Model {
        @OneToOne @MapsId SiteThing target;
    }

    /** Names the default itself, which a site may replace. */
    @Entity
    @Extends(DefaultThing.class)
    public static class DefaultThingExtra extends Model {
        @OneToOne @MapsId DefaultThing target;
    }

    @Entity
    @Extends(Gizmo.class)
    public static class GizmoExtra extends Model {
        @OneToOne @MapsId Gizmo target;
    }

    /** Does not extend Model. */
    @Entity
    @Extends(Gizmo.class)
    public static class NotAModel {
    }

    /** Targets a Model that is not among the entities handed to the registry. */
    @Entity
    @Extends(OtherModel.class)
    public static class ExtraOfUnmanaged extends Model {
        @OneToOne @MapsId OtherModel target;
    }

    @Entity
    public static class OtherModel extends Model {
    }

    @Entity
    @Extends(Gizmo.class)
    public static class NoMapsIdField extends Model {
        @OneToOne Gizmo target;
    }

    @Entity
    @Extends(Gizmo.class)
    public static class TwoMapsIdFields extends Model {
        @OneToOne @MapsId Gizmo first;
        @OneToOne @MapsId Gizmo second;
    }

    @Entity
    @Extends(GizmoExtra.class)
    public static class ExtraOfExtra extends Model {
        @OneToOne @MapsId GizmoExtra target;
    }

    /** Three extensions of Gizmo for the ordering test: order -1, then 0 by name. */
    @Entity
    @Extends(value = Gizmo.class, order = -1)
    public static class OrderZ extends Model {
        @OneToOne @MapsId Gizmo target;
    }

    @Entity
    @Extends(Gizmo.class)
    public static class OrderB extends Model {
        @OneToOne @MapsId Gizmo target;
    }

    @Entity
    @Extends(Gizmo.class)
    public static class OrderA extends Model {
        @OneToOne @MapsId Gizmo target;
    }

    /** Link typed with the replaceable base: Aquila's startup plan says which class it really points at. */
    @Entity
    @Extends(AbstractThing.class)
    public static class BaseTypedExtra extends Model {
        @OneToOne @MapsId AbstractThing target;
    }

    /** The same Java type, but plain JPA names the real class. */
    @Entity
    @Extends(AbstractThing.class)
    public static class TargetEntityExtra extends Model {
        @OneToOne(targetEntity = SiteThing.class) @MapsId AbstractThing target;
    }

    /** A module's shared superclass holding the link. */
    @MappedSuperclass
    public abstract static class ThingExtraBase extends Model {
        @OneToOne @MapsId AbstractThing target;
    }

    @Entity
    @Extends(AbstractThing.class)
    public static class InheritedLinkExtra extends ThingExtraBase {
    }

    /** Links to an entity that has nothing to do with the one it extends. */
    @Entity
    @Extends(AbstractThing.class)
    public static class UnrelatedLinkExtra extends Model {
        @OneToOne @MapsId Gizmo target;
    }

    /** The Java type fits, but {@code targetEntity} (which JPA obeys) names an unrelated entity. */
    @Entity
    @Extends(AbstractThing.class)
    public static class UnrelatedTargetEntityExtra extends Model {
        @OneToOne(targetEntity = Gizmo.class) @MapsId SiteThing target;
    }
}
