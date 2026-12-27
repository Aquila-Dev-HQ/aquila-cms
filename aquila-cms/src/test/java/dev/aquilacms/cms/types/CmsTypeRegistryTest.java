package dev.aquilacms.cms.types;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.testhost.content.TestPriorities;
import com.example.testhost.content.TestTicket;
import com.example.typefixtures.Fixtures;
import dev.aquilacms.cms.support.Records;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.EntityRegistry;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

/**
 * Which fields the public API shows. Pure unit test: the registry is built from fixture classes through a Mockito
 * stand-in for {@link EntityRegistry} (as in ItemSpecificationsTest), so no database is needed.
 */
class CmsTypeRegistryTest {

    private static CmsTypeRegistry registry(Class<?>... classes) {
        return new CmsTypeRegistry(entities(classes), mock(ConfigurableListableBeanFactory.class), Records.none());
    }

    private static EntityRegistry entities(Class<?>... classes) {
        EntityRegistry er = mock(EntityRegistry.class);
        when(er.entityClasses()).thenReturn(Set.of(classes));
        when(er.isExtension(any())).thenReturn(false);
        when(er.extensionsOf(any())).thenReturn(List.of());
        when(er.activeClass(any())).thenAnswer(i -> i.getArgument(0));
        return er;
    }

    @Test
    void linksToTypesThePublicApiDoesNotServeAreNotPublicFields() {
        CmsTypeRegistry types = registry(Fixtures.PublicLinks.class, Fixtures.Target.class, Fixtures.PublicTarget.class);
        CmsTypeDescriptor t = types.get("fx-public-links");

        assertThat(types.inPublicApi(t.field("hidden").orElseThrow())).isFalse();
        assertThat(types.inPublicApi(t.field("hiddenMany").orElseThrow())).isFalse();
        assertThat(types.inPublicApi(t.field("shown").orElseThrow())).isTrue();
        assertThat(types.inPublicApi(t.field("shownMany").orElseThrow())).isTrue();
        assertThat(types.inPublicApi(t.field("title").orElseThrow())).isTrue();
        assertThat(types.publicFields(t)).extracting(CmsFieldDescriptor::name)
                .containsExactly("title", "shown", "shownMany");
    }

    @Test
    void severalBeansOfOneOptionsClassAreAStartupError() {
        assertThatThrownBy(() -> ticketsWith(options -> {}, options -> {}))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessage(TestTicket.class.getName() + ".priority: options names " + TestPriorities.class.getName()
                        + ", but there are 2 beans of that class (options1, options2) and Spring can't choose between "
                        + "them; keep one, or mark one @Primary");
    }

    /** What startup accepts must be what {@code getBean} can resolve later, so each case is also put to Spring. */
    @Test
    void acceptsTheBeansThatSpringCanChooseBetween() {
        Consumer<RootBeanDefinition> plain = options -> {};
        Consumer<RootBeanDefinition> primary = options -> options.setPrimary(true);
        Consumer<RootBeanDefinition> fallback = options -> options.setFallback(true);
        Consumer<RootBeanDefinition> hidden = options -> options.setAutowireCandidate(false);

        assertThat(acceptedLikeSpring(plain)).isTrue();
        assertThat(acceptedLikeSpring(hidden)).isTrue();
        assertThat(acceptedLikeSpring(plain, primary)).isTrue();
        assertThat(acceptedLikeSpring(plain, fallback)).isTrue();
        assertThat(acceptedLikeSpring(plain, hidden)).isTrue();
        assertThat(acceptedLikeSpring(plain, plain)).isFalse();
        assertThat(acceptedLikeSpring(primary, primary)).isFalse();
        assertThat(acceptedLikeSpring(fallback, fallback)).isFalse();
        assertThat(acceptedLikeSpring(hidden, hidden)).isFalse();
        assertThat(acceptedLikeSpring(plain, plain, fallback)).isFalse();
    }

    @SafeVarargs
    private static boolean acceptedLikeSpring(Consumer<RootBeanDefinition>... beans) {
        boolean spring;
        try {
            optionBeans(beans).getBean(TestPriorities.class);
            spring = true;
        } catch (NoUniqueBeanDefinitionException e) {
            spring = false;
        }
        boolean ours;
        try {
            ticketsWith(beans);
            ours = true;
        } catch (AquilaStartupException e) {
            ours = false;
        }
        assertThat(ours).as("accepted at startup, as Spring's getBean does").isEqualTo(spring);
        return ours;
    }

    /** A registry holding TestTicket, whose "priority" takes its options from TestPriorities. */
    @SafeVarargs
    private static CmsTypeRegistry ticketsWith(Consumer<RootBeanDefinition>... beans) {
        return new CmsTypeRegistry(entities(TestTicket.class), optionBeans(beans), Records.none());
    }

    @SafeVarargs
    private static DefaultListableBeanFactory optionBeans(Consumer<RootBeanDefinition>... beans) {
        var beanFactory = new DefaultListableBeanFactory();
        for (int i = 0; i < beans.length; i++) {
            var definition = new RootBeanDefinition(TestPriorities.class);
            beans[i].accept(definition);
            beanFactory.registerBeanDefinition("options" + (i + 1), definition);
        }
        return beanFactory;
    }

    @Test
    void everyOtherFieldStaysPublic() {
        CmsTypeRegistry types = registry(Fixtures.All.class, Fixtures.Target.class);
        CmsTypeDescriptor t = types.get("fx-all");

        // fx-all links to fx-target, which isn't public, so only its two link fields drop out.
        assertThat(types.publicFields(t)).extracting(CmsFieldDescriptor::name)
                .doesNotContain("one", "many")
                .hasSize(t.fields().size() - 2);
    }
}
