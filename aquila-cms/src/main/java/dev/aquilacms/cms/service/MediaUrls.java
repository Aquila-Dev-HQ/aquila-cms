package dev.aquilacms.cms.service;

/** Builds the public path of a media item, shared by the sanitiser (stored html) and the API (MediaView). */
public final class MediaUrls {

    private static final String PREFIX = "/cms/media/";

    private MediaUrls() {}

    /**
     * {@code /cms/media/{id}/{safe filename}}. The filename segment is cosmetic (the file is looked up by id), so it
     * is made URL-safe by replacing characters instead of percent-encoding them: Spring Security's StrictHttpFirewall
     * rejects encoded "%" (%25) and ";" in paths with a 400, so an encoded real name could produce a dead link.
     */
    public static String path(long id, String filename) {
        return PREFIX + id + "/" + safeName(filename);
    }

    /**
     * Keeps {@code [A-Za-z0-9._-]}, turns every run of anything else into one "-", trims "-" and "." from the ends of
     * the name part, and falls back to "file" when nothing is left. The extension survives.
     */
    static String safeName(String filename) {
        String cleaned = (filename == null ? "" : filename).replaceAll("[^A-Za-z0-9._-]+", "-");
        int dot = cleaned.lastIndexOf('.');
        String stem = dot < 0 ? cleaned : cleaned.substring(0, dot);
        String ext = dot < 0 ? "" : cleaned.substring(dot + 1).replaceAll("^-+|-+$", "");
        stem = stem.replaceAll("^[-.]+|[-.]+$", "");
        if (stem.isEmpty()) {
            stem = "file";
        }
        return ext.isEmpty() ? stem : stem + "." + ext;
    }

    /** Same, prefixed with the public base URL (trailing slashes removed) when one is configured. */
    public static String url(String publicBaseUrl, long id, String filename) {
        String base = publicBaseUrl == null ? "" : publicBaseUrl.strip();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + path(id, filename);
    }
}
