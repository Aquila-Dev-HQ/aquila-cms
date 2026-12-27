package dev.aquilacms.core.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.corefixtures.AbstractDefault;
import com.example.corefixtures.AbstractMiddle;
import com.example.corefixtures.AbstractThing;
import com.example.corefixtures.BadBaseDefault;
import com.example.corefixtures.DefaultThing;
import com.example.corefixtures.NotEntityDefault;
import com.example.corefixtures.OtherThing;
import com.example.corefixtures.SiteThing;
import com.example.corefixtures.Widget;
import dev.aquilacms.core.AquilaStartupException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Plain unit test: the resolver only reads annotations and class hierarchy, so no Spring is started. */
class DefaultEntityResolverTest {

    @Test
    void defaultKeptWhenNoReplacement() {
        var r = DefaultEntityResolver.resolve(List.of(AbstractThing.class, DefaultThing.class));

        assertThat(r.excluded()).isEmpty();
        assertThat(r.activeByBase()).isEqualTo(Map.of(AbstractThing.class, DefaultThing.class));
    }

    @Test
    void defaultExcludedWhenReplaced() {
        var r = DefaultEntityResolver.resolve(List.of(DefaultThing.class, SiteThing.class));

        assertThat(r.excluded()).isEqualTo(Set.of(DefaultThing.class));
        assertThat(r.activeByBase()).isEqualTo(Map.of(AbstractThing.class, SiteThing.class));
    }

    @Test
    void abstractMappedSuperclassUnderBaseIsNotAReplacement() {
        var r = DefaultEntityResolver.resolve(
                List.of(AbstractThing.class, AbstractMiddle.class, DefaultThing.class));

        assertThat(r.excluded()).isEmpty();
        assertThat(r.activeByBase()).isEqualTo(Map.of(AbstractThing.class, DefaultThing.class));
    }

    @Test
    void twoReplacementsFail() {
        assertThatThrownBy(() -> DefaultEntityResolver.resolve(
                List.of(DefaultThing.class, SiteThing.class, OtherThing.class)))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining(SiteThing.class.getName())
                .hasMessageContaining(OtherThing.class.getName())
                .hasMessageContaining("replace the same default");
    }

    @Test
    void defaultMustBeConcreteEntityOverAbstractMappedSuperclass() {
        for (Class<?> bad : List.of(NotEntityDefault.class, AbstractDefault.class, BadBaseDefault.class)) {
            assertThatThrownBy(() -> DefaultEntityResolver.resolve(List.of(bad)))
                    .as(bad.getSimpleName())
                    .isInstanceOf(AquilaStartupException.class)
                    .hasMessageContaining(bad.getName());
        }
    }

    @Test
    void unrelatedEntitiesIgnored() {
        var r = DefaultEntityResolver.resolve(List.of(Widget.class));

        assertThat(r.excluded()).isEmpty();
        assertThat(r.activeByBase()).isEmpty();
    }
}
