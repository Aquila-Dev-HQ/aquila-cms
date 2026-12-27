package dev.aquilacms.core.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.example.coreapp.gadgets.base.AbstractGadget;
import com.example.coreapp.gadgets.base.DefaultGadget;
import com.example.coreapp.gadgets.replaced.GadgetExtra;
import com.example.coreapp.gadgets.replaced.SiteGadget;
import com.example.corefixtures.AbstractDefault;
import com.example.corefixtures.AbstractMiddle;
import com.example.corefixtures.AbstractThing;
import com.example.corefixtures.BadBaseDefault;
import com.example.corefixtures.DefaultThing;
import com.example.corefixtures.NotEntityDefault;
import com.example.corefixtures.OtherThing;
import com.example.corefixtures.SiteThing;
import com.example.corefixtures.Widget;
import com.example.corefixtures.choice.ChoiceFixtures;
import com.example.corefixtures.links.LinkFixtures.CollectionHolder;
import com.example.corefixtures.links.LinkFixtures.ThingHolder;
import com.example.corefixtures.links.LinkFixtures.ThingLinked;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.config.AquilaCoreAutoConfiguration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.LazyInitializationBeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.persistenceunit.ManagedClassNameFilter;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;

/** The rules are tested on plain classes; the bean tests start a small Spring context, without Hibernate. */
class RetargetPlanTest {

    private static final EntityCandidates CANDIDATES = EntityCandidates.of(List.of(AbstractThing.class,
            AbstractMiddle.class, DefaultThing.class, SiteThing.class, Widget.class,
            ThingLinked.class, ThingHolder.class, CollectionHolder.class));

    private static ManagedClassNameFilter dropping(Class<?>... classes) {
        List<String> dropped = List.of(classes).stream().map(Class::getName).toList();
        return name -> !dropped.contains(name);
    }

    @Test
    void ownFilterEqualsResolverAnswer() {
        assertThat(RetargetPlan.of(CANDIDATES, new DefaultEntityFilter(CANDIDATES)).resolution())
                .isEqualTo(CANDIDATES.resolution());

        // With nothing replaced, too.
        var kept = EntityCandidates.of(List.of(AbstractThing.class, DefaultThing.class));
        assertThat(RetargetPlan.of(kept, new DefaultEntityFilter(kept)).resolution()).isEqualTo(kept.resolution());
    }

    @Test
    void hostFilterChoosesActive() {
        var site = RetargetPlan.of(CANDIDATES, dropping(DefaultThing.class)).resolution();
        assertThat(site.activeByBase()).containsOnly(Map.entry(AbstractThing.class, SiteThing.class));
        assertThat(site.excluded()).containsExactly(DefaultThing.class);

        var original = RetargetPlan.of(CANDIDATES, dropping(SiteThing.class)).resolution();
        assertThat(original.activeByBase()).containsOnly(Map.entry(AbstractThing.class, DefaultThing.class));
        assertThat(original.excluded()).containsExactly(SiteThing.class);
    }

    @Test
    void hostFilterLeavingNoneOrTwoActiveIsAnError() {
        assertThatThrownBy(() -> RetargetPlan.of(CANDIDATES, dropping(DefaultThing.class, SiteThing.class)))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("keeps no entity", AbstractThing.class.getName(),
                        DefaultThing.class.getName(), SiteThing.class.getName());

        assertThatThrownBy(() -> RetargetPlan.of(CANDIDATES, name -> true))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("keeps several entities", AbstractThing.class.getName(),
                        DefaultThing.class.getName(), SiteThing.class.getName());
    }

    @Test
    void planUsesEffectiveActive() {
        assertThat(RetargetPlan.of(CANDIDATES, dropping(SiteThing.class)).retargets())
                .extracting(AssociationRetarget::declaringClass, r -> r.field().getName(), AssociationRetarget::target)
                .containsExactly(
                        tuple(CollectionHolder.class, "items", DefaultThing.class),
                        tuple(CollectionHolder.class, "others", DefaultThing.class),
                        tuple(ThingHolder.class, "own", DefaultThing.class),
                        tuple(ThingLinked.class, "inherited", DefaultThing.class));
    }

    private static final EntityCandidates TWO_REPLACEMENTS = EntityCandidates.of(List.of(AbstractThing.class,
            DefaultThing.class, SiteThing.class, OtherThing.class, ThingLinked.class, ThingHolder.class));

    @Test
    void hostFilterChoosesBetweenTwoReplacements() {
        var plan = RetargetPlan.of(TWO_REPLACEMENTS, dropping(DefaultThing.class, SiteThing.class));
        assertThat(plan.resolution().activeByBase()).containsOnly(Map.entry(AbstractThing.class, OtherThing.class));
        assertThat(plan.resolution().excluded()).containsExactlyInAnyOrder(DefaultThing.class, SiteThing.class);
        assertThat(plan.retargets()).hasSize(2)
                .<Class<?>>extracting(AssociationRetarget::target).containsOnly(OtherThing.class);

        assertThatThrownBy(() -> RetargetPlan.of(TWO_REPLACEMENTS, name -> true))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("keeps several entities", AbstractThing.class.getName(),
                        DefaultThing.class.getName(), SiteThing.class.getName(), OtherThing.class.getName());
    }

    @Test
    void ownFilterStillReportsTheResolversErrors() {
        assertThatThrownBy(() -> RetargetPlan.of(TWO_REPLACEMENTS, new DefaultEntityFilter(TWO_REPLACEMENTS)))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("replace the same default");

        // Not even an entity, so the filter is never asked about it; the rule must be checked all the same.
        var invalid = EntityCandidates.of(List.of(AbstractThing.class, NotEntityDefault.class));
        assertThatThrownBy(() -> RetargetPlan.of(invalid, new DefaultEntityFilter(invalid)))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("must be a concrete @Entity");
    }

    /** "Aquila's rule, but also leave out SiteThing": the default is replaced and the replacement is dropped. */
    @Test
    void subclassOfOwnFilterDecidesLikeAHostFilter() {
        var filter = new DefaultEntityFilter(CANDIDATES) {
            @Override
            public boolean matches(String className) {
                return super.matches(className) && !className.equals(SiteThing.class.getName());
            }
        };
        assertThatThrownBy(() -> RetargetPlan.of(CANDIDATES, filter))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("keeps no entity", AbstractThing.class.getName(),
                        DefaultThing.class.getName(), SiteThing.class.getName());
    }

    /** An invalid default that the host keeps from Hibernate does no harm, so it must not stop the startup. */
    @Test
    void invalidDefaultsTheHostFilterDropsAreIgnored() {
        var candidates = EntityCandidates.of(List.of(BadBaseDefault.class, AbstractThing.class, AbstractDefault.class));
        var plan = RetargetPlan.of(candidates, dropping(BadBaseDefault.class, AbstractDefault.class));
        assertThat(plan.resolution().activeByBase()).isEmpty();
    }

    /** Naming a dropped entity in the generated orm.xml would map it after all. */
    @Test
    void entitiesTheHostFilterDropsAreNotPlanned() {
        assertThat(RetargetPlan.of(CANDIDATES, dropping(DefaultThing.class, ThingHolder.class)).retargets())
                .<Class<?>>extracting(AssociationRetarget::declaringClass)
                .containsOnly(CollectionHolder.class);
    }

    /** The site's own list of entities, by name. Mapped superclasses need not be in it. */
    private static PersistenceManagedTypes listing(Class<?>... classes) {
        return PersistenceManagedTypes.of(Stream.of(classes).map(Class::getName).toList(), List.of());
    }

    @Test
    void entitiesTheHostListLeavesOutAreNotPlanned() {
        var plan = RetargetPlan.of(CANDIDATES, new DefaultEntityFilter(CANDIDATES),
                listing(SiteThing.class, Widget.class, CollectionHolder.class));

        assertThat(plan.retargets()).<Class<?>>extracting(AssociationRetarget::declaringClass)
                .containsOnly(CollectionHolder.class);
        assertThat(plan.resolution()).isEqualTo(CANDIDATES.resolution());
    }

    /** Boot's own list is its scan put through the filter, so it must not change anything. */
    @Test
    void listThatAgreesWithTheFilterChangesNothing() {
        var filter = new DefaultEntityFilter(CANDIDATES);
        var plan = RetargetPlan.of(CANDIDATES, filter,
                listing(SiteThing.class, Widget.class, ThingHolder.class, CollectionHolder.class));

        assertThat(plan.resolution()).isSameAs(CANDIDATES.resolution());
        assertThat(plan.retargets()).isEqualTo(RetargetPlan.of(CANDIDATES, filter, null).retargets());
    }

    /**
     * A site that wants none of a module's entities, or whose only list of classes is for a second database, must
     * start: keeping no entity for a base is an error only for what still points at the base.
     */
    @Test
    void baseWithNoKeptEntityIsFineWhenNothingKeptUsesIt() {
        var byFilter = RetargetPlan.of(CANDIDATES, dropping(DefaultThing.class, SiteThing.class, ThingHolder.class,
                CollectionHolder.class));
        var byList = RetargetPlan.of(CANDIDATES, new DefaultEntityFilter(CANDIDATES), listing(Widget.class));

        for (RetargetPlan plan : List.of(byFilter, byList)) {
            assertThat(plan.retargets()).isEmpty();
            assertThat(plan.resolution().activeByBase()).isEmpty();
            assertThat(plan.resolution().excluded()).contains(DefaultThing.class, SiteThing.class);
        }
        assertThat(byFilter.resolution().unkept().get(AbstractThing.class)).contains("ManagedClassNameFilter");
        assertThat(byList.resolution().unkept().get(AbstractThing.class)).contains("PersistenceManagedTypes");
    }

    /** As for a filter: at most one entity may be left for each base, and the list may be what decides. */
    @Test
    void hostListCountsTowardsTheActiveClass() {
        assertThat(RetargetPlan.of(CANDIDATES, name -> true, listing(DefaultThing.class)).resolution().activeByBase())
                .containsOnly(Map.entry(AbstractThing.class, DefaultThing.class));

        // Aquila's filter has already dropped the default in favour of SiteThing, so listing it doesn't bring it
        // back. ThingHolder is listed and still points at the base, so there must be an entity for it.
        for (PersistenceManagedTypes list : List.of(listing(Widget.class, ThingHolder.class),
                listing(DefaultThing.class, ThingHolder.class))) {
            assertThatThrownBy(() -> RetargetPlan.of(CANDIDATES, new DefaultEntityFilter(CANDIDATES), list))
                    .isInstanceOf(AquilaStartupException.class)
                    .hasMessageContainingAll("PersistenceManagedTypes keeps no entity", AbstractThing.class.getName(),
                            "it leaves out [" + SiteThing.class.getName() + "]")
                    .hasMessageNotContaining("ManagedClassNameFilter");
        }
    }

    /** A filter may answer only for entities; Hibernate finds the superclasses of a kept entity by itself. */
    @Test
    void mappedSuperclassTheHostFilterDropsIsStillPlanned() {
        assertThat(RetargetPlan.of(CANDIDATES, dropping(DefaultThing.class, ThingLinked.class)).retargets())
                .<Class<?>>extracting(AssociationRetarget::declaringClass)
                .contains(ThingLinked.class);
    }

    @Configuration
    @EntityScan({"com.example.coreapp.gadgets.base", "com.example.coreapp.gadgets.replaced"})
    static class Gadgets {
    }

    /** Lazy beans, so the registry (which needs Hibernate) is never created. */
    private static final ApplicationContextRunner CONTEXT = new ApplicationContextRunner()
            .withInitializer(c -> c.addBeanFactoryPostProcessor(new LazyInitializationBeanFactoryPostProcessor()))
            .withUserConfiguration(Gadgets.class)
            .withConfiguration(AutoConfigurations.of(AquilaCoreAutoConfiguration.class));

    @Test
    void beansShareOneScan() {
        CONTEXT.run(ctx -> {
            var candidates = ctx.getBean(EntityCandidates.class);
            assertThat(candidates.classes()).isSameAs(candidates.classes())
                    .contains(AbstractGadget.class, DefaultGadget.class, SiteGadget.class);
            assertThat(ctx.getBean(DefaultEntityFilter.class).resolution()).isSameAs(candidates.resolution());
            assertThat(ctx.getBean(RetargetPlan.class).resolution()).isEqualTo(candidates.resolution());
        });
    }

    @Test
    void planBeanFollowsHostFilterBean() {
        // GadgetExtra goes too: its link is typed with SiteGadget itself, so it can't be mapped without it.
        CONTEXT.withBean(ManagedClassNameFilter.class,
                () -> dropping(SiteGadget.class, GadgetExtra.class)).run(ctx -> {
            assertThat(ctx).doesNotHaveBean(DefaultEntityFilter.class);
            assertThat(ctx.getBean(RetargetPlan.class).resolution().activeByBase())
                    .containsOnly(Map.entry(AbstractGadget.class, DefaultGadget.class));
        });
    }

    @Configuration
    @EntityScan(basePackageClasses = ChoiceFixtures.class)
    static class TwoReplacements {
    }

    @Test
    void contextStartsWhenHostFilterChoosesBetweenTwoReplacements() {
        new ApplicationContextRunner()
                .withInitializer(c -> c.addBeanFactoryPostProcessor(new LazyInitializationBeanFactoryPostProcessor()))
                .withUserConfiguration(TwoReplacements.class)
                .withConfiguration(AutoConfigurations.of(AquilaCoreAutoConfiguration.class))
                .withBean(ManagedClassNameFilter.class,
                        () -> dropping(ChoiceFixtures.DefaultNote.class, ChoiceFixtures.FirstNote.class))
                .run(ctx -> assertThat(ctx.getBean(RetargetPlan.class).retargets()).singleElement()
                        .extracting(AssociationRetarget::target).isEqualTo(ChoiceFixtures.SecondNote.class));
    }

    @Test
    void creatingTheCandidatesBeanDoesNotScan() {
        // A null ResourceLoader and BeanFactory would fail at once if anything were scanned here.
        assertThat(EntityCandidates.scan(null, null)).isNotNull();
    }
}
