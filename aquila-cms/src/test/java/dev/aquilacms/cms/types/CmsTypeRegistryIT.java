package dev.aquilacms.cms.types;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestComment;
import com.example.testhost.content.TestPost;
import com.example.testhost.content.TestPostSeo;
import com.example.typefixtures.Fixtures;
import dev.aquilacms.cms.service.CmsNotFoundException;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.Model;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Boots the test host (with its H2 database) and checks what the registry discovered from its entities. */
@SpringBootTest(classes = TestHostApplication.class)
class CmsTypeRegistryIT {

    @Autowired CmsTypeRegistry registry;

    @Test
    void discoversTestTypes() {
        // Sorted by apiId. A subsequence, because the test host also holds other tests' types.
        assertThat(registry.all()).extracting(CmsTypeDescriptor::apiId)
                .containsSubsequence("test-author", "test-plain", "test-post").isSorted();
        assertThat(registry.get("test-post").entityClass()).isEqualTo(TestPost.class);
        assertThat(registry.forClass(TestPost.class)).isPresent();
    }

    @Test
    void testPostHasSeoSection() {
        CmsTypeDescriptor post = registry.get("test-post");

        assertThat(post.sections()).hasSize(2);
        assertThat(post.sections().get(0).extensionClass()).isNull();
        assertThat(post.sections().get(1)).isEqualTo(new SectionDescriptor(TestPostSeo.class, List.of("metaDescription", "ogImage", "sponsor", "sources")));
        assertThat(post.field("metaDescription").orElseThrow().owner()).isEqualTo(TestPostSeo.class);
        assertThat(post.field("author").orElseThrow().linkTarget()).isNotNull();
    }

    @Test
    void unmanagedEntitiesIgnored() {
        assertThat(registry.forClass(TestComment.class)).isEmpty();
        assertThat(registry.find("nope")).isEmpty();
        assertThatThrownBy(() -> registry.get("nope")).isInstanceOf(CmsNotFoundException.class)
                .hasMessage("unknown content type 'nope'");
    }

    @Test
    void duplicateApiIdFailsStartup() {
        // Two fixtures with the same apiId: Sub inherits Base's "fx-inherited".
        List<Class<?>> both = List.of(Fixtures.Sub.class, Fixtures.Base.class);

        assertThatThrownBy(() -> CmsTypeRegistry.build(both, c -> false, c -> List.of(), c -> c, c -> List.of(),
                (where, c) -> List.of()))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("fx-inherited").hasMessageContaining("Sub").hasMessageContaining("Base");
    }

    @Test
    void cmsTypeThatIsNotAModelFailsStartup() {
        // Entities that don't extend Model reach the builder too (via EntityRegistry.entityClasses()).
        List<Class<?>> entities = List.of(Fixtures.NotAModel.class);

        assertThatThrownBy(() -> CmsTypeRegistry.build(entities, c -> false, c -> List.of(), c -> c, c -> List.of(),
                (where, c) -> List.of()))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("NotAModel").hasMessageContaining("Model");
    }
}
