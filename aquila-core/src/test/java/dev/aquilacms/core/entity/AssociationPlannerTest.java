package dev.aquilacms.core.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.example.corefixtures.AbstractMiddle;
import com.example.corefixtures.AbstractThing;
import com.example.corefixtures.DefaultThing;
import com.example.corefixtures.SiteThing;
import com.example.corefixtures.links.LinkFixtures.CollectionHolder;
import com.example.corefixtures.links.LinkFixtures.ConcreteHolder;
import com.example.corefixtures.links.LinkFixtures.EmbeddedDefault;
import com.example.corefixtures.links.LinkFixtures.EmbeddedLink;
import com.example.corefixtures.links.LinkFixtures.MapHolder;
import com.example.corefixtures.links.LinkFixtures.MiddleCollectionHolder;
import com.example.corefixtures.links.LinkFixtures.MiddleHolder;
import com.example.corefixtures.links.LinkFixtures.NamesBase;
import com.example.corefixtures.links.LinkFixtures.NamesBaseCollection;
import com.example.corefixtures.links.LinkFixtures.NamesDefault;
import com.example.corefixtures.links.LinkFixtures.NamesMiddle;
import com.example.corefixtures.links.LinkFixtures.NamesMiddleCollection;
import com.example.corefixtures.links.LinkFixtures.OwnedByHolder;
import com.example.corefixtures.links.LinkFixtures.Owned;
import com.example.corefixtures.links.LinkFixtures.RawHolder;
import com.example.corefixtures.links.LinkFixtures.RequiredHolder;
import com.example.corefixtures.links.LinkFixtures.ThingHolder;
import com.example.corefixtures.links.LinkFixtures.ThingLinked;
import com.example.corefixtures.links.LinkFixtures.TypeVariableHolder;
import com.example.corefixtures.links.LinkFixtures.TypedDefault;
import com.example.corefixtures.links.LinkFixtures.TypedDefaultCollection;
import com.example.corefixtures.links.LinkFixtures.UnrelatedRawHolder;
import com.example.corefixtures.links.LinkFixtures.Unused;
import com.example.corefixtures.links.LinkFixtures.WildcardHolder;
import dev.aquilacms.core.AquilaStartupException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Plain unit test: the planner only reads annotations and fields, so no Spring or Hibernate is started. */
class AssociationPlannerTest {

    /** The default and its replacement are both scanned, so SiteThing is active for AbstractThing. */
    private static List<Class<?>> with(Class<?>... classes) {
        List<Class<?>> candidates = new ArrayList<>(
                List.of(AbstractThing.class, DefaultThing.class, SiteThing.class));
        candidates.addAll(List.of(classes));
        return candidates;
    }

    private static List<AssociationRetarget> plan(Class<?>... classes) {
        List<Class<?>> candidates = with(classes);
        return AssociationPlanner.plan(candidates, DefaultEntityResolver.resolve(candidates));
    }

    @Test
    void picksFieldOnEntityAndMappedSuperclass() {
        // Handed over out of order: the plan sorts by declaring class, then field.
        assertThat(plan(ThingLinked.class, ThingHolder.class))
                .extracting(AssociationRetarget::declaringClass, r -> r.field().getName(),
                        AssociationRetarget::kind, AssociationRetarget::target)
                .containsExactly(
                        tuple(ThingHolder.class, "own", AssociationKind.ONE_TO_ONE, SiteThing.class),
                        tuple(ThingLinked.class, "inherited", AssociationKind.MANY_TO_ONE, SiteThing.class));
    }

    @Test
    void picksCollectionElement() {
        assertThat(plan(CollectionHolder.class))
                .extracting(r -> r.field().getName(), AssociationRetarget::kind, AssociationRetarget::target)
                .containsExactly(
                        tuple("items", AssociationKind.MANY_TO_MANY, SiteThing.class),
                        tuple("others", AssociationKind.ONE_TO_MANY, SiteThing.class));
    }

    @Test
    void leavesConcreteAndExplicitTargetEntityAlone() {
        assertThat(plan(ConcreteHolder.class)).isEmpty();
    }

    @Test
    void ignoresMappedSuperclassWithNoEntityBelow() {
        assertThat(plan(Unused.class)).isEmpty();

        // An entity that was replaced does not count: Hibernate never sees it, or its superclass through it.
        var resolution = new DefaultEntityResolver.Resolution(
                Set.of(ThingHolder.class), Map.of(AbstractThing.class, SiteThing.class));
        assertThat(AssociationPlanner.plan(List.of(ThingLinked.class, ThingHolder.class), resolution)).isEmpty();
    }

    /** Hibernate walks up from the entity, so a superclass that wasn't scanned (a library's, say) is mapped too. */
    @Test
    void readsMappedSuperclassOutsideTheCandidates() {
        assertThat(plan(ThingHolder.class))
                .extracting(AssociationRetarget::declaringClass, r -> r.field().getName())
                .containsExactly(tuple(ThingHolder.class, "own"), tuple(ThingLinked.class, "inherited"));
    }

    @Test
    void targetEntityNamingTheBaseIsAnError() {
        for (Class<?> holder : List.of(NamesBase.class, NamesBaseCollection.class)) {
            assertThatThrownBy(() -> plan(holder))
                    .as(holder.getSimpleName())
                    .isInstanceOf(AquilaStartupException.class)
                    .hasMessageContainingAll(holder.getName() + ".named names " + AbstractThing.class.getName()
                            + " in targetEntity", "Remove the targetEntity and type the field with "
                            + AbstractThing.class.getName());
        }
    }

    /** What a host filter or list leaves behind when it keeps no entity under AbstractThing. */
    private static final DefaultEntityResolver.Resolution NONE_KEPT = new DefaultEntityResolver.Resolution(
            Set.of(DefaultThing.class, SiteThing.class), Map.of(), Map.of(AbstractThing.class, "Nothing is kept."));

    @Test
    void baseWithNoKeptEntityIsAnErrorOnlyForWhatPointsAtIt() {
        assertThat(AssociationPlanner.plan(List.of(UnrelatedRawHolder.class, Unused.class), NONE_KEPT)).isEmpty();

        // By the field's type, by targetEntity, and by a dropped entity under the base.
        Map.of(ThingHolder.class, ".own is typed with " + AbstractThing.class.getName(),
                NamesBase.class, ".named names " + AbstractThing.class.getName(),
                TypedDefault.class, ".typed is typed with " + DefaultThing.class.getName(),
                MapHolder.class, ".byName: Map-valued")
                .forEach((holder, start) -> assertThatThrownBy(
                        () -> AssociationPlanner.plan(List.of(holder), NONE_KEPT))
                        .as(holder.getSimpleName())
                        .isInstanceOf(AquilaStartupException.class)
                        .hasMessageStartingWith(holder.getName() + start));
        assertThatThrownBy(() -> AssociationPlanner.plan(List.of(ThingHolder.class), NONE_KEPT))
                .hasMessageEndingWith(". Nothing is kept.");
    }

    @Test
    void mapValuedIsAnError() {
        assertThatThrownBy(() -> plan(MapHolder.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(MapHolder.class.getName() + ".byName")
                .hasMessageContaining("Map-valued associations to a replaceable base are not supported yet");
    }

    @Test
    void unresolvableElementTypeIsAnError() {
        Map.of(WildcardHolder.class, "wildcardItems",
                RawHolder.class, "rawItems",
                TypeVariableHolder.class, "variableItems")
                .forEach((holder, field) -> assertThatThrownBy(() -> plan(holder))
                        .as(holder.getSimpleName())
                        .isInstanceOf(AquilaStartupException.class)
                        .hasMessageContaining(holder.getName() + "." + field)
                        .hasMessageContaining("concrete element type")
                        .hasMessageContaining("targetEntity"));
    }

    @Test
    void unresolvableElementAwayFromAnyBaseIsLeftToHibernate() {
        assertThat(plan(UnrelatedRawHolder.class)).isEmpty();
    }

    @Test
    void genericSingleAssociationIsLeftToHibernate() {
        // The field's erasure is Model, an abstract @MappedSuperclass, but each subclass binds the real type.
        assertThat(plan(Owned.class, OwnedByHolder.class)).isEmpty();
    }

    @Test
    void nonBaseMappedSuperclassTargetIsAnError() {
        Map.of(MiddleHolder.class, "middle", MiddleCollectionHolder.class, "middles")
                .forEach((holder, field) -> assertThatThrownBy(() -> plan(holder))
                        .as(holder.getSimpleName())
                        .isInstanceOf(AquilaStartupException.class)
                        .hasMessageContaining(holder.getName() + "." + field)
                        .hasMessageContaining(AbstractMiddle.class.getName())
                        .hasMessageContaining("must be typed with an entity, or with the base of a @DefaultEntity"));
    }

    @Test
    void embeddableIsAnError() {
        assertThatThrownBy(() -> plan(EmbeddedLink.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(EmbeddedLink.class.getName() + ".embedded")
                .hasMessageContaining(
                        "associations to a replaceable base inside an @Embeddable are not supported yet");
    }

    @Test
    void unknownAttributeIsAnError() {
        // Today's annotations have no attribute we don't know, so pretend `optional` is a new one.
        List<Class<?>> candidates = with(RequiredHolder.class);
        var resolution = DefaultEntityResolver.resolve(candidates);
        assertThatThrownBy(() -> AssociationPlanner.plan(candidates, resolution, kind -> {
            Set<String> known = new HashSet<>(kind.knownAttributes());
            known.remove("optional");
            return known;
        }))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(RequiredHolder.class.getName() + ".required")
                .hasMessageContaining("@ManyToOne(optional)");

        // An unknown attribute left at its default loses nothing, so it is accepted.
        List<Class<?>> defaults = with(CollectionHolder.class);
        assertThat(AssociationPlanner.plan(defaults, DefaultEntityResolver.resolve(defaults), kind -> Set.of()))
                .hasSize(2);
    }

    @Test
    void targetEntityNamingReplacedDefaultIsAnError() {
        assertThatThrownBy(() -> plan(NamesDefault.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(NamesDefault.class.getName() + ".named")
                .hasMessageContaining("names " + DefaultThing.class.getName()
                        + ", which has been replaced by " + SiteThing.class.getName());
    }

    @Test
    void targetEntityNamingNonBaseMappedSuperclassIsAnError() {
        for (Class<?> holder : List.of(NamesMiddle.class, NamesMiddleCollection.class)) {
            assertThatThrownBy(() -> plan(holder))
                    .as(holder.getSimpleName())
                    .isInstanceOf(AquilaStartupException.class)
                    .hasMessageContaining(holder.getName() + ".named names " + AbstractMiddle.class.getName())
                    .hasMessageContaining("must be typed with an entity, or with the base of a @DefaultEntity");
        }
    }

    @Test
    void fieldTypedWithReplacedDefaultIsAnError() {
        for (Class<?> holder : List.of(TypedDefault.class, TypedDefaultCollection.class)) {
            assertThatThrownBy(() -> plan(holder))
                    .as(holder.getSimpleName())
                    .isInstanceOf(AquilaStartupException.class)
                    .hasMessageContaining(holder.getName() + ".typed is typed with " + DefaultThing.class.getName()
                            + ", which has been replaced by " + SiteThing.class.getName())
                    .hasMessageContaining("Use the base " + AbstractThing.class.getName());
        }
    }

    @Test
    void embeddableTypedWithReplacedDefaultIsToldToUseTheReplacement() {
        // The usual advice, "use the base", would only lead to the next error: an embeddable can't hold a base.
        assertThatThrownBy(() -> plan(EmbeddedDefault.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(EmbeddedDefault.class.getName() + ".typed is typed with "
                        + DefaultThing.class.getName() + ", which has been replaced by " + SiteThing.class.getName())
                .hasMessageContaining("Use the replacement instead")
                .hasMessageNotContaining("Use the base");
    }

    @Test
    void fieldTypedWithKeptDefaultIsLeftAlone() {
        List<Class<?>> candidates = List.of(AbstractThing.class, DefaultThing.class, TypedDefault.class);
        assertThat(AssociationPlanner.plan(candidates, DefaultEntityResolver.resolve(candidates))).isEmpty();
    }

    @Test
    void encodeDecodeRoundTrips() {
        List<AssociationRetarget> plan = plan(ThingLinked.class, ThingHolder.class);

        String encoded = AssociationRetarget.encode(plan);

        // Binary names (Outer$Inner), because that is what a class loader accepts.
        assertThat(encoded).isEqualTo(
                ThingHolder.class.getName() + "#own=" + SiteThing.class.getName() + ";"
                        + ThingLinked.class.getName() + "#inherited=" + SiteThing.class.getName());
        assertThat(encoded).contains("LinkFixtures$ThingHolder");
        assertThat(AssociationRetarget.decode(encoded, AssociationPlannerTest::load)).isEqualTo(plan);
        assertThat(AssociationRetarget.decode(null, AssociationPlannerTest::load)).isEmpty();
        assertThat(AssociationRetarget.decode("  ", AssociationPlannerTest::load)).isEmpty();
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }
}
