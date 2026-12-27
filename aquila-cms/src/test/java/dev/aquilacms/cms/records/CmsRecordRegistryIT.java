package dev.aquilacms.cms.records;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestAuthorLink;
import com.example.testhost.content.TestTextSection;
import com.example.typefixtures.Fixtures;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.content.CmsRecordClasses;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/** The record classes found in the test host, from its entities and its packages. */
class CmsRecordRegistryIT {

    @Nested
    @SpringBootTest(classes = TestHostApplication.class)
    class InTheApplicationsPackages {

        @Autowired CmsRecordRegistry records;
        @Autowired CmsTypeRegistry types;
        @Autowired CmsLabels labels;

        /** Nothing in the test host lists TestTextSection or TestGallerySection. */
        @Test
        void aMixedListHoldsTheSubclassesOfItsBase() {
            CmsFieldDescriptor sections = types.get("test-post").field("sections").orElseThrow();

            assertThat(sections.type()).isEqualTo(CmsFieldType.REPEATER);
            assertThat(sections.mixed()).isTrue();
            assertThat(sections.maxLength()).isEqualTo(100000);
            assertThat(sections.records()).containsExactly("gallery", "notice", "text");
            assertThat(records.of(sections)).extracting(RecordDescriptor::name).containsExactly("gallery", "notice", "text");
            assertThat(records.forClass(TestTextSection.class)).isSameAs(records.get("text"));
            assertThat(records.find("nope")).isEmpty();
        }

        @Test
        void aPlainListHoldsItsOneClass() {
            CmsFieldDescriptor links = types.get("test-author").field("links").orElseThrow();

            assertThat(links.mixed()).isFalse();
            assertThat(records.of(links)).singleElement().satisfies(
                    d -> assertThat(d.recordClass()).isEqualTo(TestAuthorLink.class));
        }

        @Test
        void reachableRecordsIncludeNestedOnes() {
            assertThat(records.reachableFrom(types.get("test-post"))).extracting(RecordDescriptor::name)
                    .containsExactlyInAnyOrder("text", "gallery", "notice", "test-author-link");
            assertThat(records.reachableFrom(types.get("test-plain"))).isEmpty();
        }

        @Test
        void aLinkInsideARecordResolvesItsTarget() {
            assertThat(records.get("gallery").field("photographer").linkTarget()).isEqualTo(TestAuthor.class);
        }

        @Test
        void labelsFallBackToTheIdentifiers() {
            assertThat(labels.recordLabel(records.get("text"))).isEqualTo("Test text");
            assertThat(labels.fieldLabel(records.get("text").field("heading"))).isEqualTo("Heading");
        }
    }

    /** What a module does for its own record classes. */
    @TestConfiguration(proxyBeanMethods = false)
    static class ModuleRecords {
        @Bean
        CmsRecordClasses moduleRecordClasses() {
            return CmsRecordClasses.of(Fixtures.OutsideSection.class);
        }
    }

    @Nested
    @SpringBootTest(classes = TestHostApplication.class)
    @Import(ModuleRecords.class)
    class ListedInABean {

        @Autowired CmsTypeRegistry types;

        @Test
        void aListedClassOutsideThePackagesIsFound() {
            assertThat(types.get("test-post").field("sections").orElseThrow().records())
                    .containsExactly("gallery", "notice", "outside", "text");
        }
    }
}
