package dev.aquilacms.cms.config;

import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Typed view of the {@code aquila.cms.*} settings: code calls {@code siteName()} instead of looking up a key by name.
 * {@code @ConfigurationProperties} makes Spring bind application.yml values onto this record's constructor;
 * {@code @DefaultValue} supplies the value when the property is absent. On a nested record, a bare
 * {@code @DefaultValue} means "build it from its own defaults" rather than leaving it null.
 *
 * @param enabled       {@code false} switches the whole module off (see {@link AquilaCmsAutoConfiguration})
 * @param siteName      the site's name, which the admin app gets from /cms/api/admin/config
 * @param publicBaseUrl put in front of the media URLs in API responses, also those inside rich text, to make them
 *                      absolute; when it is not set they stay relative ({@code /cms/media/...})
 */
@ConfigurationProperties(prefix = "aquila.cms")
public record AquilaCmsProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("CMS") String siteName,
        @DefaultValue Admin admin,
        @DefaultValue Media media,
        String publicBaseUrl,
        @DefaultValue Cors cors) {

    /**
     * The one admin login.
     *
     * @param passwordHash an encoded hash with its prefix, such as {@code {bcrypt}...}, as
     *                     {@code dev.aquilacms.cms.tools.HashPassword} prints it. Required: the application does not
     *                     start without it.
     */
    public record Admin(@DefaultValue("admin") String username, String passwordHash) {}

    /**
     * Uploads.
     *
     * @param storagePath   the folder in which the default disk storage keeps the files
     * @param maxUploadSize the largest file the media library accepts
     */
    public record Media(
            @DefaultValue("./data/cms-media") Path storagePath,
            @DefaultValue("10MB") DataSize maxUploadSize) {}

    /**
     * Cross-origin access to the public API and the media files, GET only.
     *
     * @param allowedOrigins the origins a browser may read from; empty (the default) leaves CORS off
     */
    public record Cors(@DefaultValue List<String> allowedOrigins) {}
}
