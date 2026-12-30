package dev.aquilacms.cms.service;

import dev.aquilacms.cms.model.MediaAsset;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongFunction;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;

/**
 * The XSS boundary for rich text: host sites render the result with {@code v-html}.
 * Only a small tag safelist survives, links are limited to http/https/mailto, and images
 * are allowed only when they point at an existing library media item via {@code data-cms-media}.
 */
public class RichTextSanitizer {

    private static final String MEDIA_ATTR = "data-cms-media";
    private static final String MEDIA_PREFIX = "/cms/media/";

    // The admin app's editor allowlist (aquila-cms/admin/src/editor/allowlist.ts) must change with this list.
    private static final Safelist SAFELIST = new Safelist()
            .addTags("p", "h2", "h3", "h4", "strong", "em", "u", "s", "a", "ul", "ol", "li",
                    "blockquote", "code", "pre", "br", "hr", "img")
            .addAttributes("a", "href")
            .addProtocols("a", "href", "http", "https", "mailto")
            .addEnforcedAttribute("a", "rel", "nofollow noopener")
            // Lets root-relative links through; the DOM pass below narrows that to "/x" only.
            .preserveRelativeLinks(true)
            // No "src" here: the src is always rebuilt from the media id below.
            .addAttributes("img", MEDIA_ATTR, "alt");

    /**
     * Cleans editor HTML for storage. {@code media} looks a library item up by id: an image whose id it does not know
     * is dropped, and every other image gets its {@code src} rebuilt from the id, whatever the request said.
     *
     * @return the safe HTML and the ids of the media it shows; an empty string for null, blank or HTML with neither
     *     text nor an image (an editor's empty {@code <p></p>})
     */
    public SanitizedHtml sanitize(String html, LongFunction<Optional<MediaAsset>> media) {
        if (html == null || html.isBlank()) {
            return new SanitizedHtml("", Set.of());
        }
        // Jsoup only keeps relative links when it is given a base URL to resolve them against; it is never output.
        String cleaned = Jsoup.clean(html, "http://localhost/", SAFELIST, new Document.OutputSettings().prettyPrint(false));
        Document doc = Jsoup.parseBodyFragment(cleaned);
        doc.outputSettings().prettyPrint(false);

        for (Element a : doc.select("a[href]")) {
            // Browsers delete tab/LF/CR anywhere in a URL, so judge and store the normalised form.
            String href = a.attr("href").replaceAll("[\\u0000-\\u001f\\u007f]", "").strip();
            if (isAllowedHref(href)) {
                a.attr("href", href);
            } else {
                a.removeAttr("href");
            }
        }

        Set<Long> ids = new LinkedHashSet<>();
        for (Element img : doc.select("img")) {
            Optional<Long> id = parseId(img.attr(MEDIA_ATTR));
            Optional<MediaAsset> asset = id.flatMap(i -> media.apply(i));
            if (asset.isEmpty()) {
                img.remove();
                continue;
            }
            img.attr("src", MediaUrls.path(id.get(), asset.get().getFilename()));
            img.attr(MEDIA_ATTR, String.valueOf(id.get()));
            ids.add(id.get());
        }
        boolean hasText = !doc.body().text().replaceAll("[\\s\\u00a0]+", "").isEmpty();
        if (!hasText && doc.select("img").isEmpty()) {
            return new SanitizedHtml("", Set.of());
        }
        return new SanitizedHtml(doc.body().html(), ids);
    }

    /** Must only be called on stored, already-sanitised HTML. Prefixes library image URLs with the public base URL; a null or blank base leaves the html unchanged. */
    public String absolutize(String html, String publicBaseUrl) {
        if (html == null || publicBaseUrl == null || publicBaseUrl.isBlank()) {
            return html;
        }
        String base = publicBaseUrl.strip();
        String lower = base.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new IllegalArgumentException("public base URL must be http or https");
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        Document doc = Jsoup.parseBodyFragment(html);
        doc.outputSettings().prettyPrint(false);
        // Only img src values are rewritten; text that merely looks like a src attribute is untouched.
        for (Element img : doc.select("img[src^=" + MEDIA_PREFIX + "]")) {
            img.attr("src", base + img.attr("src"));
        }
        return doc.body().html();
    }

    /** Allows a root-relative path on this site ({@code /x}, not {@code //host}) and http, https and mailto URLs. */
    private static boolean isAllowedHref(String href) {
        // Browsers treat "\\" as "/" in http(s) URLs, so "/\\host" and "\\\\host" are protocol-relative.
        String h = href.replace('\\', '/');
        if (h.startsWith("/")) {
            return !h.startsWith("//");
        }
        String lower = h.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:");
    }

    /** A positive media id, or empty for anything else. At most 18 digits, so {@code parseLong} cannot overflow. */
    private static Optional<Long> parseId(String s) {
        if (s == null || !s.matches("[0-9]{1,18}")) {
            return Optional.empty();
        }
        long id = Long.parseLong(s);
        return id > 0 ? Optional.of(id) : Optional.empty();
    }
}
