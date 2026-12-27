package dev.aquilacms.cms.service;

import static org.assertj.core.api.Assertions.assertThat;

import dev.aquilacms.cms.model.MediaAsset;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RichTextSanitizerTest {

    private final RichTextSanitizer sanitizer = new RichTextSanitizer();

    private static MediaAsset asset(String filename) {
        MediaAsset a = new MediaAsset();
        a.setFilename(filename);
        return a;
    }

    private final LongFunction<Optional<MediaAsset>> media =
            id -> id == 3 ? Optional.of(asset("cat.png")) : id == 4 ? Optional.of(asset("my cat \"x\".png")) : Optional.empty();

    @Test
    void stripsScriptsHandlersAndJsLinks() {
        SanitizedHtml out = sanitizer.sanitize(
                "<p onclick=\"x()\">Hi<script>alert(1)</script><a href=\"javascript:alert(1)\">l</a></p>", media);
        assertThat(out.html()).contains("<p>Hi").doesNotContain("script").doesNotContain("onclick")
                .doesNotContain("javascript:");
    }

    @Test
    void keepsLibraryImageAndRewritesSrc() {
        SanitizedHtml out = sanitizer.sanitize(
                "<img data-cms-media=\"3\" src=\"https://evil/x.png\" alt=\"Cat\">", media);
        assertThat(out.html()).contains("src=\"/cms/media/3/cat.png\"").contains("alt=\"Cat\"").doesNotContain("evil");
        assertThat(out.mediaIds()).isEqualTo(Set.of(3L));
    }

    @Test
    void dropsExternalAndUnknownImages() {
        SanitizedHtml out = sanitizer.sanitize("<img src=\"https://x/y.png\"><img data-cms-media=\"99\">", media);
        assertThat(out.html()).doesNotContain("<img");
        assertThat(out.mediaIds()).isEmpty();
    }

    @Test
    void dropsImagesWithNonNumericMediaId() {
        SanitizedHtml out = sanitizer.sanitize(
                "<img data-cms-media=\"abc\"><img data-cms-media=\"-3\"><img data-cms-media=\"3x\">"
                        + "<img data-cms-media=\"99999999999999999999\">", media);
        assertThat(out.html()).doesNotContain("<img");
        assertThat(out.mediaIds()).isEmpty();
    }

    @Test
    void libraryImageDropsEventAndStyleAttributes() {
        SanitizedHtml out = sanitizer.sanitize(
                "<img data-cms-media=\"3\" alt=\"javascript:alert(1)\" onerror=\"x()\" style=\"x\">", media);
        assertThat(out.html()).doesNotContain("onerror").doesNotContain("style");
        assertThat(out.html()).contains("src=\"/cms/media/3/cat.png\"");
    }

    @Test
    void filenameIsSanitisedInSrc() {
        SanitizedHtml out = sanitizer.sanitize("<img data-cms-media=\"4\">", media);
        assertThat(out.html()).contains("src=\"/cms/media/4/my-cat-x.png\"");
    }

    @Test
    void keepsHttpLinkAndEnforcesRel() {
        SanitizedHtml out = sanitizer.sanitize("<a href=\"https://x.dev\" target=\"_blank\">l</a>", media);
        assertThat(out.html()).contains("href=\"https://x.dev\"").contains("rel=\"nofollow noopener\"")
                .doesNotContain("target");
    }

    @Test
    void sanitisingIsIdempotent() {
        SanitizedHtml once = sanitizer.sanitize("<p>a</p><img data-cms-media=\"3\" alt=\"Cat\">", media);
        SanitizedHtml twice = sanitizer.sanitize(once.html(), media);
        assertThat(twice.html()).isEqualTo(once.html());
        assertThat(twice.mediaIds()).isEqualTo(Set.of(3L));
    }

    @Test
    void keepsRootRelativeLinksButNotProtocolRelative() {
        SanitizedHtml ok = sanitizer.sanitize("<a href=\"/blog/x\">l</a>", media);
        assertThat(ok.html()).contains("href=\"/blog/x\"").contains("rel=\"nofollow noopener\"");
        assertThat(sanitizer.sanitize("<a href=\"//evil.com\">l</a>", media).html()).doesNotContain("href");
        assertThat(sanitizer.sanitize("<a href=\"/\\evil.com\">l</a>", media).html()).doesNotContain("href");
        assertThat(sanitizer.sanitize("<a href=\"relative/x\">l</a>", media).html()).doesNotContain("href");
        assertThat(sanitizer.sanitize("<a href=\"ftp://x\">l</a>", media).html()).doesNotContain("href");
        assertThat(sanitizer.sanitize("<a href=\"mailto:a@b.dev\">l</a>", media).html()).contains("href=\"mailto:a@b.dev\"");
    }

    @Test
    void controlCharsAreRemovedFromKeptHref() {
        assertThat(sanitizer.sanitize("<a href=\"/blog/&#x09;x\">l</a>", media).html()).contains("href=\"/blog/x\"");
    }

    @Test
    void emptyLookingHtmlBecomesEmptyString() {
        assertThat(sanitizer.sanitize("<p></p>", media).html()).isEmpty();
        assertThat(sanitizer.sanitize("<p> </p><br>", media).html()).isEmpty();
        assertThat(sanitizer.sanitize("<script>x</script>", media).html()).isEmpty();
        assertThat(sanitizer.sanitize("<p>x</p>", media).html()).isEqualTo("<p>x</p>");
        assertThat(sanitizer.sanitize("<img data-cms-media=\"3\">", media).html()).contains("<img");
    }

    @Test
    void canonicalisesMediaId() {
        SanitizedHtml out = sanitizer.sanitize("<img data-cms-media=\"03\">", media);
        assertThat(out.html()).contains("data-cms-media=\"3\"").contains("/cms/media/3/cat.png");
        assertThat(out.mediaIds()).isEqualTo(Set.of(3L));
    }

    @Test
    void absolutizeOnlyRewritesImgSrc() {
        String html = "<p>src=\"/cms/media/3/x\"</p><img src=\"/cms/media/3/cat.png\">";
        String out = sanitizer.absolutize(html, "https://site.dev/");
        assertThat(out).contains("<img src=\"https://site.dev/cms/media/3/cat.png\">");
        assertThat(out).contains("src=\"/cms/media/3/x\"").doesNotContain("site.dev/cms/media/3/x");
    }

    @Test
    void absolutizeRejectsNonHttpBase() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> sanitizer.absolutize("<p>x</p>", "javascript:alert(1)"))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> sanitizer.absolutize("<p>x</p>", "site.dev"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<a href=\"JaVaScRiPt:alert(1)\">x</a>",
            "<a href=\"java&#x09;script:alert(1)\">x</a>",
            "<a href=\"&#106;avascript:alert(1)\">x</a>",
            "<a href=\"//evil.com\">x</a>",
            "<a href=\"data:text/html,x\">x</a>",
            "<a href=\"/&#x09;/evil.com\">x</a>",
            "<a href=\"/&#10;/evil.com\">x</a>",
            "<a href=\"/&#13;/evil.com\">x</a>",
            "<a href=\"/&#x09;\\evil.com\">x</a>",
            "<a href=\"\\\\evil.com\">x</a>",
            "<svg onload=x>",
            "<style>p{}</style>",
            "<iframe src=x></iframe>",
            "<p style=\"x\">a</p>",
            "<img data-cms-media=\"3\" onerror=\"x\">"})
    void hostileInputRegression(String input) {
        String out = sanitizer.sanitize(input, media).html().toLowerCase();
        for (String bad : new String[] {"javascript:", "onload", "onerror", "<script", "<style", "<iframe",
                "<svg", "style=", "data:"}) {
            assertThat(out).doesNotContain(bad);
        }
        if (input.contains("evil.com") || input.contains("data:text")) {
            assertThat(out).doesNotContain("href");
        }
    }

    @Test
    void absolutize() {
        String html = "<img src=\"/cms/media/3/cat.png\">";
        assertThat(sanitizer.absolutize(html, "https://site.dev")).contains("https://site.dev/cms/media/3/cat.png");
        assertThat(sanitizer.absolutize(html, null)).isEqualTo(html);
        assertThat(sanitizer.absolutize(html, "  ")).isEqualTo(html);
    }
}
