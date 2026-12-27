package dev.aquilacms.cms.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SlugsTest {

    @Test
    void basicTitle() {
        assertThat(Slugs.fromTitle("Hello, World!")).isEqualTo("hello-world");
    }

    @Test
    void stripsDiacritics() {
        assertThat(Slugs.fromTitle("Café déjà vu")).isEqualTo("cafe-deja-vu");
    }

    @Test
    void transliteratesNonDecomposingLetters() {
        assertThat(Slugs.fromTitle("Straße Ærø łódź")).isEqualTo("strasse-aero-lodz");
        assertThat(Slugs.fromTitle("Đ Þ Œ Ł Ø")).isEqualTo("d-th-oe-l-o");
    }

    @Test
    void emojiOnlyFallsBackToEntry() {
        assertThat(Slugs.fromTitle("🎉")).isEqualTo("entry");
        assertThat(Slugs.fromTitle(null)).isEqualTo("entry");
        assertThat(Slugs.fromTitle("   ")).isEqualTo("entry");
    }

    @Test
    void longTitleIsTruncatedWithoutTrailingDash() {
        String slug = Slugs.fromTitle("word ".repeat(30));
        assertThat(slug.length()).isLessThanOrEqualTo(100);
        assertThat(slug).doesNotEndWith("-").doesNotStartWith("-");
        assertThat(Slugs.isValid(slug)).isTrue();
    }

    @Test
    void truncationLandingOnADashIsTrimmed() {
        // 99 letters, then a separator at index 99: cutting at 100 would leave a trailing dash.
        String slug = Slugs.fromTitle("a".repeat(99) + " b");
        assertThat(slug).isEqualTo("a".repeat(99));
    }

    @Test
    void validity() {
        assertThat(Slugs.isValid("a-b")).isTrue();
        assertThat(Slugs.isValid("A b")).isFalse();
        assertThat(Slugs.isValid("-a")).isFalse();
        assertThat(Slugs.isValid("a--b")).isFalse();
        assertThat(Slugs.isValid("a-")).isFalse();
        assertThat(Slugs.isValid(null)).isFalse();
        assertThat(Slugs.isValid("a".repeat(101))).isFalse();
        assertThat(Slugs.isValid("a".repeat(100))).isTrue();
    }
}
