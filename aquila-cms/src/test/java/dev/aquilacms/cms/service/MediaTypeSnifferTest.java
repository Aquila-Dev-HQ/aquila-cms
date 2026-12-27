package dev.aquilacms.cms.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class MediaTypeSnifferTest {

    private static byte[] fixture(String name) throws IOException {
        try (InputStream in = MediaTypeSnifferTest.class.getResourceAsStream("/media/" + name)) {
            return in.readAllBytes();
        }
    }

    @Test
    void recognisesEachFixture() throws IOException {
        assertThat(MediaTypeSniffer.sniff(fixture("tiny.png"))).contains("image/png");
        assertThat(MediaTypeSniffer.sniff(fixture("tiny.webp"))).contains("image/webp");
        assertThat(MediaTypeSniffer.sniff(fixture("doc.pdf"))).contains("application/pdf");
        assertThat(MediaTypeSniffer.sniff(fixture("evil.svg"))).contains("image/svg+xml");
    }

    @Test
    void textNamedPngIsRejected() throws IOException {
        assertThat(MediaTypeSniffer.sniff(fixture("fake.png"))).isEmpty();
    }

    @Test
    void recognisesJpegAndGifMagicBytes() {
        assertThat(MediaTypeSniffer.sniff(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}))
                .contains("image/jpeg");
        assertThat(MediaTypeSniffer.sniff("GIF89a....".getBytes(StandardCharsets.US_ASCII))).contains("image/gif");
    }

    @Test
    void svgMayStartWithWhitespacePrologAndComments() {
        String svg = "  \n<?xml version=\"1.0\"?>\n<!-- a --> <!-- b -->\n<svg></svg>";
        assertThat(MediaTypeSniffer.sniff(svg.getBytes(StandardCharsets.UTF_8))).contains("image/svg+xml");
    }

    @Test
    void htmlAndEmptyAndRiffWithoutWebpAreRejected() {
        assertThat(MediaTypeSniffer.sniff("<html><svg></svg></html>".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(MediaTypeSniffer.sniff(new byte[0])).isEmpty();
        assertThat(MediaTypeSniffer.sniff("RIFF....WAVE".getBytes(StandardCharsets.US_ASCII))).isEmpty();
        assertThat(MediaTypeSniffer.sniff(Arrays.copyOf(new byte[] {(byte) 0x89, 'P'}, 2))).isEmpty();
    }

    @Test
    void svgWithBomIsRecognised() {
        assertThat(MediaTypeSniffer.sniff("\uFEFF<svg></svg>".getBytes(StandardCharsets.UTF_8))).contains("image/svg+xml");
        byte[] raw = "<svg></svg>".getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[raw.length + 3];
        withBom[0] = (byte) 0xEF; withBom[1] = (byte) 0xBB; withBom[2] = (byte) 0xBF;
        System.arraycopy(raw, 0, withBom, 3, raw.length);
        assertThat(MediaTypeSniffer.sniff(withBom)).contains("image/svg+xml");
    }

    @Test
    void illustratorStyleSvgWithDoctypeIsRecognised() {
        String svg = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<!-- Generator: Adobe Illustrator 25 -->\n"
                + "<!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" \"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\">\n"
                + "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>";
        assertThat(MediaTypeSniffer.sniff(svg.getBytes(StandardCharsets.UTF_8))).contains("image/svg+xml");
    }

    @Test
    void nonSvgDoctypeAndInternalSubsetAreRejected() {
        assertThat(MediaTypeSniffer.sniff("<!DOCTYPE html><svg></svg>".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(MediaTypeSniffer.sniff("<!DOCTYPE svg [<!ENTITY x \"y\">]><svg></svg>".getBytes(StandardCharsets.UTF_8)))
                .isEmpty();
    }
}
