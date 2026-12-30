package dev.aquilacms.cms.items.values;

import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.core.AquilaStartupException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Finds the converter for a field type. Spring passes in every {@link FieldConverter} bean (injecting a
 * {@code List<Interface>} collects all beans of that type).
 *
 * <p>Overriding: when two converters claim a type, the one declared <em>outside</em>
 * {@code dev.aquilacms.cms} wins, so a site (or module) replaces a built-in just by defining a bean. Two outside
 * converters for one type is ambiguous and stops startup.
 */
public class FieldConverters {

    private final Map<CmsFieldType, FieldConverter> byType = new EnumMap<>(CmsFieldType.class);

    /**
     * Settles which converter serves each field type, by the rule above.
     *
     * @throws AquilaStartupException when two converters from outside the CMS claim one type, or two of its own do
     */
    public FieldConverters(List<FieldConverter> converters) {
        Map<CmsFieldType, List<FieldConverter>> claims = new EnumMap<>(CmsFieldType.class);
        for (FieldConverter c : converters) {
            for (CmsFieldType t : c.types()) {
                claims.computeIfAbsent(t, k -> new ArrayList<>()).add(c);
            }
        }
        claims.forEach((type, claimants) -> {
            List<FieldConverter> outside = claimants.stream().filter(c -> !isBuiltIn(c)).toList();
            if (outside.size() == 1) {
                byType.put(type, outside.get(0));
            } else if (outside.isEmpty() && claimants.size() == 1) {
                byType.put(type, claimants.get(0));
            } else {
                throw new AquilaStartupException("More than one converter claims the field type " + type + ": "
                        + claimants.stream().map(c -> c.getClass().getName()).toList());
            }
        });
    }

    /** The converter for the type. Throws {@code IllegalArgumentException} when no bean claims it. */
    public FieldConverter get(CmsFieldType type) {
        FieldConverter c = byType.get(type);
        if (c == null) {
            throw new IllegalArgumentException("No converter for field type " + type);
        }
        return c;
    }

    // Package-based, so it needs no marker annotation: the CMS's own converters all live under dev.aquilacms.cms.
    private static boolean isBuiltIn(FieldConverter c) {
        String pkg = c.getClass().getPackageName();
        return pkg.equals("dev.aquilacms.cms") || pkg.startsWith("dev.aquilacms.cms.");
    }
}
