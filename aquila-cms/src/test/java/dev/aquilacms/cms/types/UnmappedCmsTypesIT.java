package dev.aquilacms.cms.types;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestForgotEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * The startup warning in the real test host. The property only gives this class a Spring context of its own (Spring
 * caches one context per distinct configuration and reuses it across test classes), so the application really starts
 * while the output is captured. Starting at all is part of the assertion: an unmapped {@code @CmsType} never stops it.
 */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(classes = TestHostApplication.class, properties = "aquila.test.context=unmapped-cms-types")
class UnmappedCmsTypesIT {

    @Autowired UnmappedCmsTypes check;
    @Autowired CmsTypeRegistry types;

    @Test
    void warnsAboutTheClassThatForgotEntityAndNothingElse(CapturedOutput output) {
        assertThat(output).contains("WARN").contains(TestForgotEntity.class.getName()
                + " is marked @CmsType but is not a JPA entity, so the CMS ignores it. Add @Entity to make it a "
                + "content type.");
        // The abstract base in the same package is a legitimate @CmsType base.
        assertThat(output).doesNotContain("TestUnmappedBase is marked @CmsType");
        assertThat(check.found()).containsExactly(TestForgotEntity.class);
        // Still ignored: never a type.
        assertThat(types.find("test-forgot-entity")).isEmpty();
        assertThat(types.forClass(TestForgotEntity.class)).isEmpty();
    }
}
