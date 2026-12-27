package dev.aquilacms.cms.types;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.typefixtures.unmapped.UnmappedFixtures;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

/**
 * Which {@code @CmsType} classes startup warns about. Pure unit test: it scans a fixture package of its own, with no
 * Spring context or database.
 */
class UnmappedCmsTypesTest {

    private static List<Class<?>> scan() {
        return UnmappedCmsTypes.candidates(List.of("com.example.typefixtures.unmapped"), new DefaultResourceLoader(),
                UnmappedCmsTypesTest.class.getClassLoader());
    }

    @Test
    void scanFindsConcreteClassesCarryingCmsTypeDirectlyOrInherited() {
        assertThat(scan()).containsExactlyInAnyOrder(UnmappedFixtures.Forgot.class, UnmappedFixtures.ForgotModel.class,
                UnmappedFixtures.InheritsCmsType.class, UnmappedFixtures.ConcreteMappedBase.class,
                UnmappedFixtures.ReplacedDefault.class);
    }

    @Test
    void warnsOnlyAboutClassesThatForgotEntity() {
        // Nothing in the package is mapped, as if Hibernate never saw any of it.
        assertThat(UnmappedCmsTypes.unmapped(scan(), Set.of())).containsExactly(UnmappedFixtures.Forgot.class,
                UnmappedFixtures.ForgotModel.class, UnmappedFixtures.InheritsCmsType.class);
    }

    @Test
    void mappedClassesAreNotWarnedAbout() {
        assertThat(UnmappedCmsTypes.unmapped(scan(), Set.of(UnmappedFixtures.Forgot.class)))
                .doesNotContain(UnmappedFixtures.Forgot.class);
    }

    @Test
    void messageNamesTheClassAndTheFix() {
        assertThat(UnmappedCmsTypes.message(UnmappedFixtures.Forgot.class)).isEqualTo(
                "com.example.typefixtures.unmapped.UnmappedFixtures$Forgot is marked @CmsType but is not a JPA entity, "
                        + "so the CMS ignores it. Add @Entity to make it a content type.");
        assertThat(UnmappedCmsTypes.message(UnmappedFixtures.ForgotModel.class)).endsWith(
                "Add @Entity and extend dev.aquilacms.core.Model to make it a content type.");
    }
}
