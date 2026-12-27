package dev.aquilacms.cms.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Rules for URL slugs. */
public final class Slugs {

    public static final int MAX_LENGTH = 100;
    private static final Pattern VALID = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    private Slugs() {}

    public static String fromTitle(String title) {
        if (title == null) {
            return "entry";
        }
        String s = Normalizer.normalize(title, Normalizer.Form.NFD)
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

    public static boolean isValid(String slug) {
        return slug != null && slug.length() <= MAX_LENGTH && VALID.matcher(slug).matches();
    }
}
