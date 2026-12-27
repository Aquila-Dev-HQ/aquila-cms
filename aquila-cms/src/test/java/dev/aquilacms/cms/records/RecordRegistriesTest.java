package dev.aquilacms.cms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.typefixtures.Fixtures;
import dev.aquilacms.cms.support.Records;
import org.junit.jupiter.api.Test;

/** How Hibernate's side finds the registry of its own application, with several applications in one JVM. */
class RecordRegistriesTest {

    @Test
    void aRegistryIsFoundWhileItsApplicationRuns() {
        CmsRecordRegistry trees = Records.of(Fixtures.Tree.class);
        CmsRecordRegistry heroes = Records.of(Fixtures.HeroSection.class);
        trees.afterPropertiesSet();
        heroes.afterPropertiesSet();

        assertThat(RecordRegistries.knowing(Fixtures.Tree.class)).isSameAs(trees);
        assertThat(RecordRegistries.knowing(Fixtures.HeroSection.class)).isSameAs(heroes);

        trees.destroy();
        heroes.destroy();
        assertThatThrownBy(() -> RecordRegistries.knowing(Fixtures.Tree.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContainingAll("Fixtures$Tree", "before the CMS had looked up the site's record classes",
                        "the CMS must be switched on in this application");
    }

    @Test
    void noRecordsNeedNoRegistry() {
        RecordCodec codec = new RecordCodec(() -> RecordRegistries.knowing(Fixtures.Tree.class));

        assertThat(codec.decode(null, Fixtures.Tree.class)).isEmpty();
        assertThat(codec.encode(java.util.List.of())).isNull();
        assertThatThrownBy(() -> codec.decode("[{}]", Fixtures.Tree.class)).isInstanceOf(IllegalStateException.class);
    }
}
