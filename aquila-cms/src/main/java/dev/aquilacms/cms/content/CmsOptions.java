package dev.aquilacms.cms.content;

import java.util.Map;

/**
 * The choices of a select field that aren't a Java enum, for a list only known at run time. Implement it on a Spring
 * bean and name the class in {@link CmsField#options()}; the field itself stays a {@code String} holding the chosen
 * value.
 */
public interface CmsOptions {

    /**
     * Value to label, in display order (so use a {@code LinkedHashMap}; {@code Map.of} has no order). Called on each
     * request and never cached by the CMS, so the list may change while the site runs.
     */
    Map<String, String> options();
}
