package dev.aquilacms.cms.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Rules for URL slugs. */
public final class Slugs {

    /** The length of the {@code slug} column (see {@code Publication}). */
    public static final int MAX_LENGTH = 100;
    // Lower-case ASCII letters and digits in groups joined by single hyphens: none at either end, none doubled.
    private static final Pattern VALID = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    private Slugs() {}

    /**
     * Makes a valid slug of a title: accents removed, lower-cased, every run of other characters turned into one
     * hyphen, cut to {@link #MAX_LENGTH}. Returns {@code "entry"} when nothing usable is left (or for {@code null}).
     */
    public static String fromTitle(String title) {
        if (title == null) {
            return "entry";
        }
        String s = Normalizer.normalize(title, Normalizer.Form.NFD)
                // NFD splits an accented letter into the letter and its accent (a combining mark, \p{M}), dropped here.
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                // Letters that do not decompose under NFD would otherwise be dropped.
                .replace("ß", "ss").replace("æ", "ae").replace("ø", "o").replace("ł", "l")
                .replace("đ", "d").replace("þ", "th").replace("œ", "oe")
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (s.length() > MAX_LENGTH) {
            s = s.substring(0, MAX_LENGTH).replaceAll("-+$", "");
        }
        return s.isEmpty() ? "entry" : s;
    }

    /** Whether an editor-supplied slug may be stored as it is: not null, within the length, in the slug form. */
    public static boolean isValid(String slug) {
        return slug != null && slug.length() <= MAX_LENGTH && VALID.matcher(slug).matches();
    }
}
