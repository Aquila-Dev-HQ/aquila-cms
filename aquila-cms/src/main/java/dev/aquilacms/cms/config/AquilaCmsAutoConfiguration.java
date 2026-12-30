package dev.aquilacms.cms.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ResourceLoader;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;

/**
 * Entry point that switches the whole CMS module on.
 *
 * <p>{@code @AutoConfiguration} marks this as configuration a host app picks up automatically: Spring Boot reads the
 * class name from META-INF/spring/...AutoConfiguration.imports in our jar, so the host needs no explicit setup.
 *
 * <p>{@code @ConditionalOnWebApplication} and {@code @ConditionalOnProperty} make it conditional: it only loads in a
 * servlet web app, and can be turned off with {@code aquila.cms.enabled=false} (it defaults to on when missing).
 *
 * <p>{@code @EnableConfigurationProperties} registers {@link AquilaCmsProperties} as a bean bound from application.yml.
 * {@code @Import} lists each bean of the module (explicit, instead of component scanning the host's packages).
 */
// beforeName: run before Boot's servlet web-security auto-configuration, so our SecurityFilterChain bean already exists
// when Boot decides whether to create its default "everything needs login" chain (it then backs off).
@AutoConfiguration(before = {HibernateJpaAutoConfiguration.class, DataJpaRepositoriesAutoConfiguration.class},
        beforeName = "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration")
@ConditionalOnWebApplication(type = Type.SERVLET)
@ConditionalOnProperty(prefix = "aquila.cms", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AquilaCmsProperties.class)
// Adds dev.aquilacms.cms to the packages Boot scans for @Entity classes and Spring Data repositories. It ADDS to the
// host's own packages (it does not replace them); "before = ..." above makes sure our package is registered first.
@AutoConfigurationPackage(basePackages = "dev.aquilacms.cms")
// Everything is listed explicitly because nothing component-scans the module: a new service or controller has to be
// added here.
@Import({CmsMigrationConfiguration.class, CmsSecurityConfiguration.class, AdminPageConfiguration.class,
        dev.aquilacms.cms.admin.AdminPlugins.class,
        dev.aquilacms.cms.controller.admin.AuthController.class, dev.aquilacms.cms.controller.CmsExceptionHandler.class,
        dev.aquilacms.cms.controller.admin.MediaAdminController.class,
        dev.aquilacms.cms.controller.publicapi.MediaFileController.class,
        dev.aquilacms.cms.service.MediaService.class, MediaStorageConfiguration.class, MultipartLimitCheck.class,
        CmsUploadLimitExceptionResolver.class, dev.aquilacms.cms.service.RichTextSanitizer.class,
        dev.aquilacms.cms.types.CmsTypeRegistry.class, dev.aquilacms.cms.types.UnmappedCmsTypes.class,
        dev.aquilacms.cms.types.CmsOptionSources.class,
        // One bean per field type (FieldConverters picks between them), then the binder that uses them.
        dev.aquilacms.cms.items.values.TextConverter.class, dev.aquilacms.cms.items.values.RichTextConverter.class,
        dev.aquilacms.cms.items.values.NumberConverter.class, dev.aquilacms.cms.items.values.BooleanConverter.class,
        dev.aquilacms.cms.items.values.DateConverter.class, dev.aquilacms.cms.items.values.DateTimeConverter.class,
        dev.aquilacms.cms.items.values.SelectConverter.class, dev.aquilacms.cms.items.values.TagsConverter.class,
        dev.aquilacms.cms.items.values.MediaConverter.class, dev.aquilacms.cms.items.values.MediaListConverter.class,
        dev.aquilacms.cms.items.values.LinkConverter.class, dev.aquilacms.cms.items.values.LinksConverter.class,
        dev.aquilacms.cms.items.values.RepeaterConverter.class,
        dev.aquilacms.cms.items.values.FieldConverters.class, dev.aquilacms.cms.items.ItemBinder.class,
        dev.aquilacms.cms.items.ItemReferences.class, dev.aquilacms.cms.items.ReferenceFinder.class, dev.aquilacms.cms.items.ItemStore.class,
        dev.aquilacms.cms.items.RevisionService.class, dev.aquilacms.cms.items.ItemService.class,
        dev.aquilacms.cms.items.ItemRepositories.class, dev.aquilacms.cms.items.ItemSearch.class,
        dev.aquilacms.cms.items.BulkService.class, dev.aquilacms.cms.controller.admin.AdminItemAssembler.class,
        dev.aquilacms.cms.controller.admin.TypeAdminController.class, dev.aquilacms.cms.controller.admin.ItemAdminController.class,
        dev.aquilacms.cms.items.PublicItemService.class, dev.aquilacms.cms.controller.publicapi.ContentController.class,
        dev.aquilacms.cms.controller.publicapi.TypeController.class})
public class AquilaCmsAutoConfiguration {

    // Spring passes the bound properties into the constructor (constructor injection); failing here aborts startup.
    /**
     * Refuses to start without a usable admin password: {@code aquila.cms.admin.password-hash} must be set and must
     * begin with an encoder prefix such as {@code {bcrypt}}.
     */
    public AquilaCmsAutoConfiguration(AquilaCmsProperties properties) {
        String hash = properties.admin().passwordHash();
        if (hash == null || hash.isBlank()) {
            throw new IllegalStateException("aquila.cms.admin.password-hash must be set. Generate one by running "
                    + "dev.aquilacms.cms.tools.HashPassword <password> on the host application's runtime classpath, "
                    + "or with: htpasswd -bnBC 10 \"\" <password> | tr -d ':\\n' (then prefix the result with {bcrypt})");
        }
        // Fail at startup, not at the first login: the delegating password encoder needs the {id} prefix.
        if (!hash.startsWith("{")) {
            throw new IllegalStateException(
                    "aquila.cms.admin.password-hash must be an encoded hash like {bcrypt}... (got a value without a "
                            + "{id} prefix)");
        }
    }

    /**
     * Checks the entities' lists of records just before Hibernate starts. A {@code HibernatePropertiesCustomizer} is
     * meant for changing Hibernate's settings; it is used here because Boot calls it at exactly that moment (as
     * {@code AquilaCoreAutoConfiguration} explains), and an exception from it stops the startup with our message.
     *
     * <p>{@code PersistenceManagedTypes} is the list of classes Boot gives to Hibernate. There is none when the
     * application builds its own {@code EntityManagerFactory}; the same mistakes then still stop the startup, with
     * Hibernate's message first. Keep the parameter's name: with two such beans Spring picks the one it names, as it
     * does for Boot. {@code static}, because the JPA setup needs this early, before this class is created.
     */
    @Bean
    public static HibernatePropertiesCustomizer aquilaCmsRecordFieldCheck(
            ObjectProvider<PersistenceManagedTypes> persistenceManagedTypes, ConfigurableBeanFactory beanFactory) {
        return settings -> {
            PersistenceManagedTypes types = persistenceManagedTypes.getIfUnique();
            if (types != null) {
                dev.aquilacms.cms.records.RecordFieldCheck.check(types.getManagedClassNames(),
                        beanFactory.getBeanClassLoader());
            }
        };
    }

    /**
     * The site's record classes. Asking for the {@code EntityRegistry} makes Spring start Hibernate first, whose list
     * of mapped entities is where the scan begins. An {@code ObjectProvider} accepts that there are no
     * {@code CmsRecordClasses} beans; a plain parameter would make one mandatory.
     */
    @Bean
    public dev.aquilacms.cms.records.CmsRecordRegistry aquilaCmsRecordRegistry(dev.aquilacms.core.EntityRegistry entities,
            ConfigurableListableBeanFactory beanFactory, ResourceLoader resourceLoader,
            ObjectProvider<dev.aquilacms.cms.content.CmsRecordClasses> listed) {
        return new dev.aquilacms.cms.records.CmsRecordRegistry(dev.aquilacms.cms.records.RecordScanner.scanApplication(
                entities, beanFactory, resourceLoader, listed.orderedStream().toList()));
    }

    // @Bean on a method registers its return value as a bean, an object that Spring keeps and hands to other beans that
    // ask for its type. Spring injects the MessageSource parameter; there is always one, because the context registers
    // a "messageSource" bean, which Boot backs with the host's messages.properties when it has one.
    // @ConditionalOnMissingBean lets a host supply its own CmsLabels and have ours back off.
    /** The labels of types, fields and records, looked up in the site's messages file. */
    @Bean
    @ConditionalOnMissingBean
    public dev.aquilacms.cms.types.CmsLabels aquilaCmsLabels(MessageSource messageSource) {
        return new dev.aquilacms.cms.types.CmsLabels(messageSource);
    }
}
