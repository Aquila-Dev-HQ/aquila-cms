package dev.aquilacms.cms.items.values;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.TestHostApplication;
import com.example.testhost.converters.ShoutingTextConverter;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.core.AquilaStartupException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * A nested {@code @TestConfiguration} adds beans to the test host's context for this class only,
 * here a site's converter for {@code text}.
 */
// Explicit classes switch off the automatic pickup of nested configuration, so it is imported by name.
@SpringBootTest(classes = TestHostApplication.class)
@Import(FieldConvertersIT.HostConverter.class)
class FieldConvertersIT {

    @TestConfiguration
    static class HostConverter {
        @Bean
        ShoutingTextConverter shoutingTextConverter() {
            return new ShoutingTextConverter();
        }
    }

    @Autowired FieldConverters converters;

    @Test
    void hostConverterReplacesBuiltIn() {
        assertThat(converters.get(CmsFieldType.TEXT)).isInstanceOf(ShoutingTextConverter.class);
        assertThat(converters.get(CmsFieldType.LONG_TEXT)).isInstanceOf(ShoutingTextConverter.class);
        assertThat(converters.get(CmsFieldType.NUMBER)).isInstanceOf(NumberConverter.class);
    }

    @Test
    void twoOutsideConvertersForOneTypeFailStartup() {
        List<FieldConverter> clash = List.of(new TextConverter(), new ShoutingTextConverter(),
                new ShoutingTextConverter());

        assertThatThrownBy(() -> new FieldConverters(clash)).isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("TEXT");
    }
}
