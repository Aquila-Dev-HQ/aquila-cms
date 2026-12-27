package com.example.corefixtures.links;

import com.example.corefixtures.AbstractMiddle;
import com.example.corefixtures.AbstractThing;
import com.example.corefixtures.DefaultThing;
import com.example.corefixtures.SiteThing;
import com.example.corefixtures.Widget;
import dev.aquilacms.core.Model;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plain fixtures for the association planner unit test. No JPA runs: only annotations and fields are
 * read, so some of these would not boot in Hibernate. Nested so one file holds the many small variants.
 */
@SuppressWarnings({"rawtypes", "unused"})
public final class LinkFixtures {

    private LinkFixtures() {
    }

    @MappedSuperclass
    public abstract static class ThingLinked extends Model {
        @ManyToOne AbstractThing inherited;
    }

    @Entity
    public static class ThingHolder extends ThingLinked {
        @OneToOne AbstractThing own;
        String title;
    }

    @Entity
    public static class CollectionHolder extends Model {
        @ManyToMany List<AbstractThing> items;
        @OneToMany Set<AbstractThing> others;
        @OneToMany List<Widget> widgets;
    }

    @Entity
    public static class ConcreteHolder extends Model {
        @ManyToOne Widget widget;
        @ManyToOne SiteThing concrete;
        @ManyToOne(targetEntity = SiteThing.class) AbstractThing explicit;
        @OneToMany(targetEntity = SiteThing.class) List explicitRaw;
    }

    /** No entity below it in the candidates. */
    @MappedSuperclass
    public abstract static class Unused extends Model {
        @ManyToOne AbstractThing thing;
    }

    @Entity
    public static class MapHolder extends Model {
        @ManyToMany Map<String, AbstractThing> byName;
    }

    @Entity
    public static class WildcardHolder extends Model {
        @OneToMany List<? extends AbstractThing> wildcardItems;
    }

    /** A raw list says nothing about its element, so it matters only next to a base-typed field. */
    @Entity
    public static class RawHolder extends Model {
        @OneToMany List rawItems;
        @ManyToOne AbstractThing other;
    }

    @Entity
    public static class TypeVariableHolder<T extends AbstractThing> extends Model {
        @OneToMany List<T> variableItems;
    }

    /** Unreadable, but no replaceable base in sight: Hibernate's business, not Aquila's. */
    @Entity
    public static class UnrelatedRawHolder extends Model {
        @OneToMany List widgets;
    }

    /** The generic-superclass pattern: each subclass binds {@code T}, which Hibernate resolves itself. */
    @MappedSuperclass
    public abstract static class Owned<T extends Model> extends Model {
        @ManyToOne T owner;
    }

    @Entity
    public static class OwnedByHolder extends Owned<ConcreteHolder> {
    }

    @Entity
    public static class MiddleHolder extends Model {
        @ManyToOne AbstractMiddle middle;
    }

    @Entity
    public static class MiddleCollectionHolder extends Model {
        @OneToMany List<AbstractMiddle> middles;
    }

    @Embeddable
    public static class EmbeddedLink {
        @ManyToOne AbstractThing embedded;
    }

    @Embeddable
    public static class EmbeddedDefault {
        @ManyToOne DefaultThing typed;
    }

    @Entity
    public static class NamesDefault extends Model {
        @ManyToOne(targetEntity = DefaultThing.class) AbstractThing named;
    }

    /** Hibernate keeps a {@code targetEntity} as written, so the base named there can't be pointed elsewhere. */
    @Entity
    public static class NamesBase extends Model {
        @ManyToOne(targetEntity = AbstractThing.class) AbstractThing named;
    }

    @Entity
    public static class NamesBaseCollection extends Model {
        @OneToMany(targetEntity = AbstractThing.class) List named;
    }

    @Entity
    public static class NamesMiddle extends Model {
        @ManyToOne(targetEntity = AbstractMiddle.class) AbstractMiddle named;
    }

    @Entity
    public static class NamesMiddleCollection extends Model {
        @OneToMany(targetEntity = AbstractMiddle.class) List named;
    }

    @Entity
    public static class TypedDefault extends Model {
        @ManyToOne DefaultThing typed;
    }

    @Entity
    public static class TypedDefaultCollection extends Model {
        @OneToMany List<DefaultThing> typed;
    }

    @Entity
    public static class RequiredHolder extends Model {
        @ManyToOne(optional = false) AbstractThing required;
    }
}
