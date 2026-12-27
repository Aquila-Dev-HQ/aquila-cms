package dev.aquilacms.cms.config;

import static org.assertj.core.api.Assertions.assertThat;

import dev.aquilacms.cms.repository.CmsMediaAssetRepository;
import dev.aquilacms.cms.repository.CmsReferenceRepository;
import dev.aquilacms.cms.repository.CmsRevisionRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

class AutoConfigurationSwitchTest {

    // The module's migrations need a DataSource, so we include Boot's (it picks the embedded H2 on the test classpath).
    // ContextRunner boots a tiny throwaway Spring context per test, with only the config we list. Boot's security
    // auto-configuration is listed too: it is what provides the HttpSecurity builder our filter chain is made from.
    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class, SecurityAutoConfiguration.class,
                    ServletWebSecurityAutoConfiguration.class, AquilaCmsAutoConfiguration.class));

    @Test
    void enabledByDefault() {
        // The services need JPA repositories and the type registry needs aquila-core's EntityRegistry; this slim
        // context has no JPA, so Mockito stand-ins are registered (a mock's modelEntities() is an empty set). The item
        // binder also needs an EntityManager and a Bean Validation Validator, which Boot's JPA/validation configs give.
        runner.withBean(dev.aquilacms.core.EntityRegistry.class, () -> Mockito.mock(dev.aquilacms.core.EntityRegistry.class))
                .withBean(jakarta.persistence.EntityManager.class, () -> Mockito.mock(jakarta.persistence.EntityManager.class))
                .withBean(jakarta.validation.Validator.class, () -> Mockito.mock(jakarta.validation.Validator.class))
                .withBean(CmsReferenceRepository.class, () -> Mockito.mock(CmsReferenceRepository.class))
                .withBean(CmsRevisionRepository.class, () -> Mockito.mock(CmsRevisionRepository.class))
                .withBean(CmsMediaAssetRepository.class, () -> Mockito.mock(CmsMediaAssetRepository.class))
                .withPropertyValues("aquila.cms.admin.password-hash={bcrypt}x")
                .run(context -> assertThat(context).hasSingleBean(AquilaCmsAutoConfiguration.class));
    }

    @Test
    void disabledByProperty() {
        runner.withPropertyValues("aquila.cms.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(AquilaCmsAutoConfiguration.class));
    }

    /**
     * Pins a consequence the docs spell out: switching the module off removes ITS security chain, but Boot's default
     * "every URL needs a login" chain then comes back (spring-security is still on the classpath). So with
     * aquila.cms.enabled=false the host must define its own SecurityFilterChain (or exclude Boot's servlet web
     * security auto-configuration), otherwise all host URLs answer 401.
     */
    @Test
    void disabledModuleLeavesBootsDefaultChainToLockDownTheHost() {
        runner.withPropertyValues("aquila.cms.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean("aquilaCmsSecurityFilterChain");
            assertThat(context).doesNotHaveBean(CmsAuthenticator.class);
            assertThat(context).doesNotHaveBean(CmsUploadLimitExceptionResolver.class);
            assertThat(context).hasSingleBean(org.springframework.security.web.SecurityFilterChain.class);
        });
    }

    @Test
    void failsWithoutPasswordHash() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            Throwable root = context.getStartupFailure();
            while (root.getCause() != null) {
                root = root.getCause();
            }
            assertThat(root.getMessage()).contains("aquila.cms.admin.password-hash must be set");
        });
    }

    @Test
    void failsFastOnPasswordHashWithoutEncoderPrefix() {
        // A plain or truncated hash would otherwise only blow up (500) at the first login attempt.
        runner.withPropertyValues("aquila.cms.admin.password-hash=$2a$10$abcdefghijklmnopqrstuv").run(context -> {
            assertThat(context).hasFailed();
            Throwable root = context.getStartupFailure();
            while (root.getCause() != null) {
                root = root.getCause();
            }
            assertThat(root.getMessage())
                    .contains("aquila.cms.admin.password-hash must be an encoded hash like {bcrypt}...");
        });
    }
}
