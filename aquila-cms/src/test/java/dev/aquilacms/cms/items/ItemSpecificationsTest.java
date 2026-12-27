package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.typefixtures.Fixtures;
import dev.aquilacms.cms.support.Records;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.EntityRegistry;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * The startup check of {@code @CmsType(defaultSort)}. Pure unit test: the registry is built from fixture classes
 * through a Mockito stand-in for {@link EntityRegistry} (as in ConvertersTest), so no database is needed.
 */
@ExtendWith(OutputCaptureExtension.class)
class ItemSpecificationsTest {

    private static CmsTypeRegistry registry(Class<?>... classes) {
        EntityRegistry er = mock(EntityRegistry.class);
        when(er.entityClasses()).thenReturn(Set.of(classes));
        when(er.isExtension(any())).thenReturn(false);
        when(er.extensionsOf(any())).thenReturn(List.of());
        when(er.activeClass(any())).thenAnswer(i -> i.getArgument(0));
        return new CmsTypeRegistry(er, mock(ConfigurableListableBeanFactory.class), Records.none());
    }

    @Test
    void badDefaultSortFailsNamingTypeAndKey() {
        CmsTypeRegistry types = registry(Fixtures.BadDefaultSort.class);

        assertThatThrownBy(() -> ItemSpecifications.checkDefaultSort(types.get("fx-bad-sort"), types))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("Fixtures$BadDefaultSort", "defaultSort = \"-title,tags\"",
                        "cannot sort by 'tags'");
    }

    @Test
    void publishedAtNeedsAPublishableType() {
        CmsTypeRegistry types = registry(Fixtures.PublishedAtWithoutPublication.class);

        assertThatThrownBy(() -> ItemSpecifications.checkDefaultSort(types.get("fx-unpublishable-sort"), types))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("cannot sort by 'publishedAt'");
    }

    @Test
    void validDefaultSortsPass() {
        CmsTypeRegistry types = registry(Fixtures.GoodDefaultSort.class, Fixtures.Target.class);

        assertThatCode(() -> ItemSpecifications.checkDefaultSort(types.get("fx-good-sort"), types))
                .doesNotThrowAnyException();
        assertThatCode(() -> ItemSpecifications.checkDefaultSort(types.get("fx-target"), types))
                .doesNotThrowAnyException(); // no defaultSort at all
    }

    @Test
    void itemSearchRunsTheCheckWhenSpringCreatesIt() {
        CmsTypeRegistry types = registry(Fixtures.BadDefaultSort.class);

        assertThatThrownBy(() -> new ItemSearch(null, null, null, types))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("cannot sort by 'tags'");
    }

    @Test
    void publicTypeWarnsAboutADefaultSortKeyThatPublicListsSkip(CapturedOutput output) {
        CmsTypeRegistry types = registry(Fixtures.PublicHiddenDefaultSort.class, Fixtures.Target.class);

        assertThatCode(() -> ItemSpecifications.checkDefaultSort(types.get("fx-public-hidden-sort"), types))
                .doesNotThrowAnyException();
        assertThat(output).contains("WARN").contains(Fixtures.PublicHiddenDefaultSort.class.getName()
                + ": default sort key 'hidden' is left out of public lists because the field is not in the public API");
    }

    @Test
    void privateTypeDoesNotWarnAboutItsDefaultSort(CapturedOutput output) {
        CmsTypeRegistry types = registry(Fixtures.PrivateHiddenDefaultSort.class, Fixtures.Target.class);

        ItemSpecifications.checkDefaultSort(types.get("fx-private-hidden-sort"), types);
        assertThat(output).doesNotContain("is left out of public lists");
    }
}
