package dev.aquilacms.cms.config;

import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Typed view of the {@code aquila.cms.*} settings: code calls {@code siteName()} instead of looking up a key by name.
 * {@code @ConfigurationProperties} makes Spring bind application.yml values onto this record's constructor;
 * {@code @DefaultValue} supplies the value when the property is absent.
 */
@ConfigurationProperties(prefix = "aquila.cms")
public record AquilaCmsProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("CMS") String siteName,
        @DefaultValue Admin admin,
        @DefaultValue Media media,
        String publicBaseUrl,
        @DefaultValue Cors cors) {

    public record Admin(@DefaultValue("admin") String username, String passwordHash) {}

    public record Media(
            @DefaultValue("./data/cms-media") Path storagePath,
            @DefaultValue("10MB") DataSize maxUploadSize) {}

    public record Cors(@DefaultValue List<String> allowedOrigins) {}
}
