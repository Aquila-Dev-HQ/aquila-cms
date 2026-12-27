package dev.aquilacms.cms.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MediaUrlsTest {

    @Test
    void keepsSafeNames() {
        assertThat(MediaUrls.path(7, "photo_1.final-v2.png")).isEqualTo("/cms/media/7/photo_1.final-v2.png");
    }

    @Test
    void replacesRunsOfUnsafeCharactersWithOneDash() {
        assertThat(MediaUrls.path(1, "my photo.png")).isEqualTo("/cms/media/1/my-photo.png");
        assertThat(MediaUrls.path(1, "100%.png")).isEqualTo("/cms/media/1/100.png");
        assertThat(MediaUrls.path(1, "a;b c.png")).isEqualTo("/cms/media/1/a-b-c.png");
        assertThat(MediaUrls.path(1, "a \"x\" / b.png")).isEqualTo("/cms/media/1/a-x-b.png");
    }

    @Test
    void fallsBackToFileKeepingTheExtension() {
        assertThat(MediaUrls.path(2, "日本語.png")).isEqualTo("/cms/media/2/file.png");
        assertThat(MediaUrls.path(2, "..")).isEqualTo("/cms/media/2/file");
        assertThat(MediaUrls.path(2, null)).isEqualTo("/cms/media/2/file");
        assertThat(MediaUrls.path(2, "")).isEqualTo("/cms/media/2/file");
    }

    @Test
    void urlAddsTheBase() {
        assertThat(MediaUrls.url("https://x.dev//", 3, "a b.png")).isEqualTo("https://x.dev/cms/media/3/a-b.png");
    }
}
