package dev.aquilacms.cms.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;

/**
 * ApplicationContextRunner starts a tiny Spring context per test (no web server, no database), which is enough to test
 * a bean that only reads properties. It does not fire ApplicationReadyEvent by itself, so the test publishes it.
 */
@ExtendWith(OutputCaptureExtension.class)
class MultipartLimitCheckTest {

    @Configuration
    @EnableConfigurationProperties(AquilaCmsProperties.class)
    static class Config {
        @org.springframework.context.annotation.Bean
        MultipartLimitCheck check(AquilaCmsProperties props, org.springframework.core.env.Environment env) {
            return new MultipartLimitCheck(props, env);
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

    private void fireReady(org.springframework.context.ConfigurableApplicationContext ctx) {
        ctx.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0], ctx, Duration.ZERO));
    }

    @Test
    void warnsWhenHostLimitLower(CapturedOutput output) {
        runner.withPropertyValues("spring.servlet.multipart.max-file-size=1MB",
                "spring.servlet.multipart.max-request-size=10MB").run(this::fireReady);
        assertThat(output).contains("Raise spring.servlet.multipart.max-file-size and max-request-size")
                .contains("spring.servlet.multipart.max-file-size (1MB) is below aquila.cms.media.max-upload-size (10MB)");
    }

    @Test
    void warnsWhenRequestLimitLower(CapturedOutput output) {
        runner.withPropertyValues("spring.servlet.multipart.max-file-size=10MB",
                "spring.servlet.multipart.max-request-size=2MB").run(this::fireReady);
        assertThat(output).contains("spring.servlet.multipart.max-request-size (2MB) is below");
    }

    @Test
    void silentWhenBothLimitsHaveHeadroom(CapturedOutput output) {
        runner.withPropertyValues("spring.servlet.multipart.max-file-size=10MB",
                "spring.servlet.multipart.max-request-size=11MB").run(this::fireReady);
        assertThat(output).doesNotContain("Aquila CMS: spring.servlet.multipart");
    }

    @Test
    void warnsWhenRequestLimitEqualsModuleLimit(CapturedOutput output) {
        // The request limit counts multipart framing too, so equal to the file limit leaves no headroom.
        runner.withPropertyValues("spring.servlet.multipart.max-file-size=10MB",
                "spring.servlet.multipart.max-request-size=10MB").run(this::fireReady);
        assertThat(output).contains("spring.servlet.multipart.max-request-size (10MB) is not above");
    }
}
