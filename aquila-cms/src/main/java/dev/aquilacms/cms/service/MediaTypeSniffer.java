package dev.aquilacms.cms.service;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decides a file's type from its first bytes. The type the client claims (header or file name) is never trusted. */
public final class MediaTypeSniffer {

    /** Leading whitespace, XML prolog, comments or a DOCTYPE naming svg (no internal subset), repeated, before the root element. */
    private static final Pattern SVG_PREAMBLE = Pattern.compile(
            "\\A(?:\\s+|<\\?xml.*?\\?>|<!--.*?-->|<!DOCTYPE\\s+svg\\b[^>\\[]*>)*", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private MediaTypeSniffer() {}

    /**
     * The MIME type of a JPEG, PNG, GIF, WebP, PDF or SVG file, recognised by its signature ("magic bytes"); empty for
     * anything else, which the CMS then refuses. {@code head} may be the whole file: only its start is read.
     */
    public static Optional<String> sniff(byte[] head) {
        if (startsWith(head, 0xFF, 0xD8, 0xFF)) {
            return Optional.of("image/jpeg");
        }
        if (startsWith(head, 0x89, 'P', 'N', 'G')) {
            return Optional.of("image/png");
        }
        if (startsWith(head, 'G', 'I', 'F', '8')) {
            return Optional.of("image/gif");
        }
        if (startsWith(head, 'R', 'I', 'F', 'F') && head.length >= 12 && head[8] == 'W' && head[9] == 'E'
                && head[10] == 'B' && head[11] == 'P') {
            return Optional.of("image/webp");
        }
        if (startsWith(head, '%', 'P', 'D', 'F')) {
            return Optional.of("application/pdf");
        }
        if (isSvg(head)) {
            return Optional.of("image/svg+xml");
        }
        return Optional.empty();
    }

    /**
     * Whether the first 1024 bytes, read as UTF-8, begin with an {@code <svg} root element after an optional byte
     * order mark and preamble. SVG is text, so it has no magic bytes to compare.
     */
    private static boolean isSvg(byte[] head) {
        int n = Math.min(head.length, 1024);
        String text = new String(head, 0, n, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) { // UTF-8 byte order mark (EF BB BF) decodes to U+FEFF
            text = text.substring(1);
        }
        Matcher m = SVG_PREAMBLE.matcher(text);
        // Every part of the pattern is optional, so find() always matches (possibly nothing) and end() is safe to call.
        m.find();
        return text.startsWith("<svg", m.end());
    }

    /** Whether {@code head} begins with the given bytes. They are ints because a Java byte is signed (0xFF is -1). */
    private static boolean startsWith(byte[] head, int... magic) {
        if (head.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if ((head[i] & 0xFF) != magic[i]) {
                return false;
            }
        }
        return true;
    }
}
